import dev.universaladmin.proxy.ProxyChecks;
import dev.universaladmin.proxy.ProxyLog;
import dev.universaladmin.proxy.ProxySettings;
import java.nio.file.Path;
import java.util.UUID;

/**
 * The part of the proxy plugins that talks to the database, out of the built jar and without a proxy: reads the
 * config.yml, connects, and says what would happen to these players - see proxy.mjs. The two jars have their libraries
 * under different names, so this is compiled against the one it runs with.
 *
 * <p>Usage: {@code java --class-path <plugin.jar and what a proxy brings> ProxyLogin.java <config folder> <uuid>:<name>...}
 */
public class ProxyLogin {

    public static void main(String[] args) throws Exception {
        ProxyChecks checks = new ProxyChecks(ProxySettings.load(Path.of(args[0])), new ProxyLog() {
            @Override
            public void info(String message) {
                say("log", message);
            }

            @Override
            public void warn(String message) {
                say("warning", message);
            }
        });
        checks.start("e2e");
        for (int i = 1; i < args.length; i++) {
            String[] player = args[i].split(":");
            var refusal = checks.refusalFor(checks.check(UUID.fromString(player[0]), player[1], "127.0.0.1"), permission -> false);
            say(player[1], refusal.map(found -> found.kind() + " " + found.message()).orElse("welcome"));
        }
        checks.close();
    }

    private static void say(String about, String text) {
        System.out.println(about + "\t" + text.replaceAll("\\s+", " "));
    }
}
