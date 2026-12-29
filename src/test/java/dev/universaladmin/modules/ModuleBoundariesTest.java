package dev.universaladmin.modules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * A built-in module does not use another module's classes - otherwise
 * neither can be switched off or changed on its own. What one module offers
 * the others is an interface outside {@code modules} in the {@code
 * ServiceRegistry} or a registry such as {@code PlayerMenuRegistry}; see
 * docs/development/architecture-rules.md.
 */
class ModuleBoundariesTest {

    /**
     * Known violations, as {@code file -> class}. Only ever remove entries
     * here; the test also fails for one that no longer exists.
     */
    private static final Set<String> KNOWN = Set.of();

    private static final Path MODULES = Path.of("src/main/java/dev/universaladmin/modules");
    private static final Pattern COMMENT = Pattern.compile("/\\*.*?\\*/|//[^\\n]*", Pattern.DOTALL);
    private static final Pattern REFERENCE = Pattern.compile("\\bdev\\.universaladmin\\.modules\\.(\\w+)\\.[\\w.*]+");

    @Test
    void noModuleUsesAnotherModulesClasses() throws IOException {
        Set<String> found = new TreeSet<>();
        List<Path> files;
        try (Stream<Path> tree = Files.walk(MODULES)) {
            files = tree.filter(file -> file.toString().endsWith(".java")).toList();
        }
        for (Path file : files) {
            found.addAll(violations(MODULES.relativize(file).toString().replace('\\', '/'), Files.readString(file)));
        }

        assertTrue(files.size() > 100, "Looked in the wrong place: " + MODULES.toAbsolutePath());
        assertEquals(new TreeSet<>(KNOWN), found);
    }

    @Test
    void itSeesEveryKindOfReference() {
        assertEquals(Set.of("chat/A.java -> dev.universaladmin.modules.players.B"),
                violations("chat/A.java", "import dev.universaladmin.modules.players.B;"));
        assertEquals(Set.of("chat/A.java -> dev.universaladmin.modules.players.B.of"),
                violations("chat/A.java", "import static dev.universaladmin.modules.players.B.of;"));
        assertEquals(Set.of("chat/A.java -> dev.universaladmin.modules.players.gui.*"),
                violations("chat/A.java", "import dev.universaladmin.modules.players.gui.*;"));
        assertEquals(Set.of("chat/A.java -> dev.universaladmin.modules.players.B"),
                violations("chat/A.java", "class A { dev.universaladmin.modules.players.B field; }"));

        assertEquals(Set.of(), violations("chat/gui/A.java", """
                package dev.universaladmin.modules.chat.gui;
                import dev.universaladmin.gui.PlayerTools;
                import dev.universaladmin.modules.chat.B;
                /** Like {@link dev.universaladmin.modules.players.B}. */
                class A { } // not dev.universaladmin.modules.players.B
                """));
    }

    private static Set<String> violations(String file, String source) {
        String module = file.substring(0, file.indexOf('/'));
        Set<String> found = new TreeSet<>();
        Matcher references = REFERENCE.matcher(COMMENT.matcher(source).replaceAll(""));
        while (references.find()) {
            if (!references.group(1).equals(module)) {
                found.add(file + " -> " + references.group());
            }
        }
        return found;
    }
}
