package dev.universaladmin.modules.ranks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.command.CommandRegistry;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.module.ModuleRegistry;
import dev.universaladmin.module.ModuleState;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Ranks that did not start protect nobody, and an unknown command would not tell the owner. */
class RanksFailureTest {

    private final List<String> log = new ArrayList<>();
    private final CommandRegistry commands = new CommandRegistry();

    private boolean start(ModuleState state) {
        Logger logger = Logger.getAnonymousLogger();
        logger.setFilter(record -> {
            assertEquals(Level.SEVERE, record.getLevel());
            log.add(record.getMessage());
            return false;
        });
        ModuleRegistry modules = mock(ModuleRegistry.class);
        when(modules.state(RanksModule.ID)).thenReturn(state);
        return RanksFailure.announce(modules, commands, logger);
    }

    @Test
    void theLogAndTheCommandSayThatNobodyIsProtected() {
        assertTrue(start(ModuleState.FAILED));

        assertEquals(1, log.size());
        assertTrue(log.getFirst().contains("Nobody is protected"), log.getFirst());
        assertTrue(commands.find("ranks").isPresent());
    }

    /** The console of a server that starts scrolls by unread. */
    @Test
    void whoeverMaySeeTheRanksIsToldAfterJoining() {
        Plugin plugin = mock(Plugin.class, RETURNS_DEEP_STUBS);
        when(plugin.getServer().getScheduler().runTaskLater(eq(plugin), any(Runnable.class), anyLong())).thenAnswer(call -> {
            call.<Runnable>getArgument(1).run();
            return null;
        });
        RanksFailure.JoinWarning warning = new RanksFailure.JoinWarning(plugin, RealMessages.load("en_US"));
        Player admin = mock(Player.class);
        when(admin.locale()).thenReturn(Locale.US);
        when(admin.hasPermission(RanksPermissions.VIEW.value())).thenReturn(true);
        Player player = mock(Player.class);

        warning.onJoin(new PlayerJoinEvent(admin, (Component) null));
        warning.onJoin(new PlayerJoinEvent(player, (Component) null));

        ArgumentCaptor<Component> told = ArgumentCaptor.forClass(Component.class);
        verify(admin).sendMessage(told.capture());
        String text = PlainTextComponentSerializer.plainText().serialize(told.getValue());
        assertTrue(text.contains("Nobody is protected"), text);
        verify(player, never()).sendMessage(any(Component.class));
    }

    @Test
    void nothingIsSaidWhenTheyRun() {
        assertFalse(start(ModuleState.ENABLED));

        assertEquals(List.of(), log);
        assertTrue(commands.find("ranks").isEmpty());
    }
}
