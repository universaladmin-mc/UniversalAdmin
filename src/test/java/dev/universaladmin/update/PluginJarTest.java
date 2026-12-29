package dev.universaladmin.update;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.universaladmin.update.UpdateProblem.Reason;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** A version the server would refuse to start does not replace the one that runs. */
class PluginJarTest {

    private static final UpdateTarget TAB = new UpdateTarget("Tab", "someone/tab", "tab-", "1.0.0", Path.of("tab.jar"));
    private static final PluginJar.Host HOST = new PluginJar.Host("1.21.11", 21, Set.of("UniversalAdmin")::contains);
    private static final String GOOD = "name: Tab\nmain: x.Main\napi-version: '1.21.7'\ndepend: [UniversalAdmin]\n";

    @Test
    void whatStartsHereIsFine() {
        assertDoesNotThrow(() -> PluginJar.check(PluginJars.jar(GOOD, 21), TAB, HOST));
        assertDoesNotThrow(() -> PluginJar.check(PluginJars.jar("name: Tab\nmain: x.Main\n", 17), TAB, HOST), "says nothing else");
        assertDoesNotThrow(() -> PluginJar.check(PluginJars.jar(GOOD, 21), TAB, new PluginJar.Host("26.4.1", 25, name -> true)));
    }

    @Test
    void whatNeedsANewerMinecraftIsNot() {
        assertEquals(UpdateProblem.of(Reason.NEEDS_MINECRAFT, "26.1"), problem(GOOD.replace("1.21.7", "26.1"), 21));
    }

    @Test
    void whatNeedsANewerJavaIsNot() {
        assertEquals(UpdateProblem.of(Reason.NEEDS_JAVA, "25"), problem(GOOD, 25));
    }

    @Test
    void whatNeedsAPluginThatIsMissingIsNot() {
        assertEquals(UpdateProblem.of(Reason.NEEDS_PLUGIN, "Vault"), problem(GOOD.replace("[UniversalAdmin]", "[UniversalAdmin, Vault]"), 21));
    }

    /** The server compares the names inside the jars: it would never install it, and say nothing. */
    @Test
    void anotherPluginOrNoneIsNot() {
        UpdateProblem wrong = new UpdateProblem(Reason.WRONG_PLUGIN, List.of("Tab"));
        assertEquals(wrong, problem(GOOD.replace("name: Tab", "name: Other"), 21));
        assertEquals(wrong, problem("name: [", 21));
        assertEquals(wrong, problem(GOOD.replace("x.Main", "y.Main"), 21));
        assertEquals(wrong, assertThrows(UpdateException.class,
                () -> PluginJar.check("not a jar".getBytes(StandardCharsets.UTF_8), TAB, HOST)).problem());
    }

    private static UpdateProblem problem(String description, int javaVersion) {
        return assertThrows(UpdateException.class, () -> PluginJar.check(PluginJars.jar(description, javaVersion), TAB, HOST)).problem();
    }
}
