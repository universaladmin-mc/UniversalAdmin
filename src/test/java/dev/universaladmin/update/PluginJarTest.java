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
    private static final String GOOD = "name: Tab\nversion: 2.0.0\nmain: x.Main\napi-version: '1.21.7'\ndepend: [UniversalAdmin]\n";

    @Test
    void whatStartsHereIsFine() {
        assertDoesNotThrow(() -> PluginJar.check(PluginJars.jar(GOOD, 21), TAB, "2.0.0", HOST));
        assertDoesNotThrow(() -> PluginJar.check(PluginJars.jar("name: Tab\nversion: v2.0\nmain: x.Main\n", 17), TAB, "2.0.0", HOST), "says nothing else");
        assertDoesNotThrow(() -> PluginJar.check(PluginJars.jar(GOOD, 21), TAB, "2.0.0", new PluginJar.Host("26.4.1", 25, name -> true)));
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

    /** It could be older than what runs, and would be offered again after every restart. */
    @Test
    void aJarThatSaysItIsAnotherVersionIsNot() {
        assertEquals(UpdateProblem.of(Reason.WRONG_VERSION, "1.9.0"), problem(GOOD.replace("2.0.0", "1.9.0"), 21));
        assertEquals(UpdateProblem.of(Reason.WRONG_VERSION, "2.0.0-SNAPSHOT"), problem(GOOD.replace("2.0.0", "2.0.0-SNAPSHOT"), 21));
        assertEquals(UpdateProblem.of(Reason.WRONG_VERSION, "?"), problem(GOOD.replace("version: 2.0.0\n", ""), 21));
    }

    /** The server compares the names inside the jars: it would never install it, and say nothing. */
    @Test
    void anotherPluginOrNoneIsNot() {
        UpdateProblem wrong = new UpdateProblem(Reason.WRONG_PLUGIN, List.of("Tab"));
        assertEquals(wrong, problem(GOOD.replace("name: Tab", "name: Other"), 21));
        assertEquals(wrong, problem("name: [", 21));
        assertEquals(wrong, problem(GOOD.replace("x.Main", "y.Main"), 21));
        assertEquals(wrong, assertThrows(UpdateException.class,
                () -> PluginJar.check("not a jar".getBytes(StandardCharsets.UTF_8), TAB, "2.0.0", HOST)).problem());
    }

    private static UpdateProblem problem(String description, int javaVersion) {
        return assertThrows(UpdateException.class, () -> PluginJar.check(PluginJars.jar(description, javaVersion), TAB, "2.0.0", HOST)).problem();
    }
}
