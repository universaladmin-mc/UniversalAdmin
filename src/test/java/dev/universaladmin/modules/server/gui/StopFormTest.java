package dev.universaladmin.modules.server.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.server.task.RestartScript;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The times on offer: the usual ones, and the server's own countdown if it is another one. */
class StopFormTest {

    @Test
    void theUsualTimes() {
        assertEquals(List.of(0, 60, 300, 600), StopForm.offered(60));
        assertEquals(List.of(0, 60, 300, 600), StopForm.offered(0));
    }

    @Test
    void theConfiguredCountdownIsOneOfThem() {
        assertEquals(List.of(0, 30, 60, 300, 600), StopForm.offered(30));
        assertEquals(List.of(0, 60, 300, 600, 900), StopForm.offered(900));
    }

    /** Better read before than after the click: without the script Paper only stops the server. */
    @Test
    void theRestartFormSaysThatThereIsNoScript(@TempDir Path folder) throws IOException {
        assertTrue(read(folder, false).contains("there is no restart script (./start.sh, see spigot.yml)"), read(folder, false));
        assertFalse(read(folder, true).contains("restart script"), read(folder, true));

        Files.createFile(folder.resolve("start.sh"));
        assertFalse(read(folder, false).contains("restart script"), read(folder, false));
    }

    private static String read(Path folder, boolean shutdown) {
        ServerGuiContext ctx = new ServerGuiContext(null, RealMessages.load("en_US"), null, null, null, null, null, null, null, new RestartScript(folder), null);
        return PlainTextComponentSerializer.plainText().serialize(new StopForm(ctx, shutdown).whatHappens());
    }
}
