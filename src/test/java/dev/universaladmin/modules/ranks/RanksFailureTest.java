package dev.universaladmin.modules.ranks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.command.CommandRegistry;
import dev.universaladmin.module.ModuleRegistry;
import dev.universaladmin.module.ModuleState;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

/** Ranks that did not start protect nobody, and an unknown command would not tell the owner. */
class RanksFailureTest {

    private final List<String> log = new ArrayList<>();
    private final CommandRegistry commands = new CommandRegistry();

    private void start(ModuleState state) {
        Logger logger = Logger.getAnonymousLogger();
        logger.setFilter(record -> {
            assertEquals(Level.SEVERE, record.getLevel());
            log.add(record.getMessage());
            return false;
        });
        ModuleRegistry modules = mock(ModuleRegistry.class);
        when(modules.state(RanksModule.ID)).thenReturn(state);
        RanksFailure.announce(modules, commands, logger);
    }

    @Test
    void theLogAndTheCommandSayThatNobodyIsProtected() {
        start(ModuleState.FAILED);

        assertEquals(1, log.size());
        assertTrue(log.getFirst().contains("Nobody is protected"), log.getFirst());
        assertTrue(commands.find("ranks").isPresent());
    }

    @Test
    void nothingIsSaidWhenTheyRun() {
        start(ModuleState.ENABLED);

        assertEquals(List.of(), log);
        assertTrue(commands.find("ranks").isEmpty());
    }
}
