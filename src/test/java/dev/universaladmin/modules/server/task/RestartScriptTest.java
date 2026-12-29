package dev.universaladmin.modules.server.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RestartScriptTest {

    @TempDir
    private Path folder;

    @ParameterizedTest
    @ValueSource(strings = {"./start.sh", "start.sh", "./start.sh --memory 4G"})
    void aScriptIsFoundAlsoWithArguments(String configured) throws IOException {
        configure(configured);
        assertFalse(new RestartScript(folder).exists());

        Files.createFile(folder.resolve("start.sh"));

        assertTrue(new RestartScript(folder).exists());
        assertEquals(configured, new RestartScript(folder).script());
    }

    /** The folder itself is no script. */
    @ParameterizedTest
    @ValueSource(strings = {"", " ", " start.sh"})
    void nothingBeforeTheFirstSpaceIsNoScript(String configured) throws IOException {
        configure(configured);
        Files.createFile(folder.resolve("start.sh"));

        assertFalse(new RestartScript(folder).exists());
    }

    @Test
    void withoutASettingItIsTheOneOfPaper() {
        assertEquals("./start.sh", new RestartScript(folder).script());
    }

    /** Paper 26.4 moves everything from spigot.yml there, and ignores one that somebody puts back. */
    @Test
    void sincePaper264ItIsInPaperGlobalYml() throws IOException {
        Files.createDirectories(folder.resolve("config"));
        Files.writeString(folder.resolve("config/paper-global.yml"), "watchdog:\n  restart-on-crash: true\n  restart-script: ./again.sh\n");
        Files.createFile(folder.resolve("again.sh"));

        assertEquals("./again.sh", new RestartScript(folder).script());
        assertTrue(new RestartScript(folder).exists());

        configure("./put-back.sh");
        assertEquals("./again.sh", new RestartScript(folder).script());
    }

    private void configure(String script) throws IOException {
        Files.writeString(folder.resolve("spigot.yml"), "settings:\n  restart-script: '" + script + "'\n");
    }
}
