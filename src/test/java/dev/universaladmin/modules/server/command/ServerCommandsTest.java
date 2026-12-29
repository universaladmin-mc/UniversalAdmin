package dev.universaladmin.modules.server.command;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** {@code /admin server restart 5m Update}: a time is a time, every other word starts the reason. */
class ServerCommandsTest {

    @Test
    void aTimeIsRecognised() {
        assertEquals(Optional.of(Duration.ofMinutes(5)), ServerCommands.ServerControl.time("5m"));
        assertEquals(Optional.of(Duration.ofSeconds(90)), ServerCommands.ServerControl.time("1m30s"));
        assertEquals(Optional.of(Duration.ZERO), ServerCommands.ServerControl.time("NOW"));
    }

    @Test
    void aReasonIsNot() {
        for (String word : new String[] {"Update", "5", "0s", "permanent", "m", "2nd", ""}) {
            assertEquals(Optional.empty(), ServerCommands.ServerControl.time(word), word);
        }
    }
}
