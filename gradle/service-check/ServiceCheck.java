import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Service file check, run by the Gradle task {@code verifyServiceFiles} for every shaded jar. A library that looks for
 * parts of itself does so through the files in {@code META-INF/services}. Moving the library to another package
 * without rewriting these files breaks that in silence: up to 2.4.0 the MariaDB driver in the plugin's jar found none
 * of its login methods and value types, so nobody could log in to MySQL 8 with its default one. Tests do not see it,
 * they run with the libraries as they were published.
 *
 * <p>Usage: {@code java --class-path <plugin.jar> ServiceCheck.java <plugin.jar>}; exits with 1 if something is missing.
 */
public class ServiceCheck {

    private static final String SERVICES = "META-INF/services/";

    private static final List<String> problems = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        Path jar = Path.of(args[0]);
        Set<String> classes = new HashSet<>();
        Map<String, List<String>> services = new TreeMap<>();
        read(jar, classes, services);

        services.forEach((service, providers) -> {
            if (!classes.contains(service) && !isInJava(service)) {
                problems.add("the service " + service + " itself is not in the jar");
            }
            providers.stream().filter(provider -> !classes.contains(provider))
                    .forEach(provider -> problems.add(service + " names " + provider + ", which is not in the jar"));
        });
        checkDriver(classes);

        if (!problems.isEmpty()) {
            System.out.println(jar.getFileName() + ": the service files do not fit the classes (mergeServiceFiles() in shadowJar?)");
            problems.forEach(problem -> System.out.println("  - " + problem));
            System.exit(1);
        }
        System.out.println(jar.getFileName() + ": " + services.size() + " service files, everything they name is there.");
    }

    private static void read(Path file, Set<String> classes, Map<String, List<String>> services) throws Exception {
        try (ZipInputStream jar = new ZipInputStream(Files.newInputStream(file))) {
            for (ZipEntry entry = jar.getNextEntry(); entry != null; entry = jar.getNextEntry()) {
                String name = entry.getName();
                if (name.endsWith(".class")) {
                    classes.add(name.substring(0, name.length() - ".class".length()).replace('/', '.'));
                } else if (name.startsWith(SERVICES) && !entry.isDirectory()) {
                    List<String> providers = new String(jar.readAllBytes(), StandardCharsets.UTF_8).lines()
                            .map(line -> line.replaceFirst("#.*", "").trim()).filter(line -> !line.isEmpty()).toList();
                    if (services.put(name.substring(SERVICES.length()), providers) != null) {
                        problems.add(name + " is in the jar twice, only one of them is read");
                    }
                }
            }
        }
    }

    private static boolean isInJava(String name) {
        try {
            ClassLoader.getPlatformClassLoader().loadClass(name);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    /** Asks the driver itself, wherever it was moved to: what it finds is what counts. */
    private static void checkDriver(Set<String> classes) throws Exception {
        List<String> drivers = classes.stream().filter(name -> name.endsWith(".mariadb.jdbc.Driver")).toList();
        if (drivers.size() != 1) {
            problems.add("expected one MariaDB driver, found " + drivers);
            return;
        }
        String driver = drivers.getFirst().substring(0, drivers.getFirst().length() - "Driver".length());
        Class<?> configurationType = Class.forName(driver + "Configuration");
        Object configuration = configurationType.getMethod("parse", String.class).invoke(null, "jdbc:mariadb://localhost/test");

        // The default login of MySQL 8.
        finds("the login method caching_sha2_password", () -> Class.forName(driver + "plugin.authentication.AuthenticationPluginLoader")
                .getMethod("get", String.class, configurationType).invoke(null, "caching_sha2_password", configuration));
        finds("the TLS plugin DEFAULT", () -> Class.forName(driver + "plugin.tls.TlsSocketPluginLoader")
                .getMethod("get", String.class).invoke(null, "DEFAULT"));
        finds("how to send a Long", () -> {
            var canEncode = Class.forName(driver + "plugin.Codec").getMethod("canEncode", Object.class);
            for (Object codec : (Object[]) configurationType.getMethod("codecs").invoke(configuration)) {
                if ((boolean) canEncode.invoke(codec, 5L)) {
                    return codec;
                }
            }
            return null;
        });
    }

    private interface Search {
        Object run() throws Exception;
    }

    private static void finds(String what, Search search) {
        String reason = "";
        try {
            if (search.run() != null) {
                return;
            }
        } catch (Exception e) {
            reason = ": " + Stream.iterate((Throwable) e, cause -> cause != null, Throwable::getCause)
                    .reduce((first, last) -> last).orElse(e).getMessage();
        }
        problems.add("the MariaDB driver does not find " + what + reason);
    }
}
