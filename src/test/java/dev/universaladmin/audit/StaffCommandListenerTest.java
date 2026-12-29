package dev.universaladmin.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class StaffCommandListenerTest {

    private final List<AuditEvent> recorded = new ArrayList<>();
    private final Player sarah = mock(Player.class);
    private final Player ben = mock(Player.class);

    @Test
    void aCommandOfTheTeamIsRecordedWithTheOneItWasDoneTo() {
        type("/give Ben diamond 64", true, true, true);

        AuditEvent entry = recorded.getFirst();
        assertEquals("Sarah_K", entry.actor().displayName());
        assertEquals("Ben", entry.target().displayName());
        assertEquals("/give Ben diamond 64", entry.metadata().get("arg.0"));
        assertEquals("/give", entry.metadata().get("arg.1"));
        assertEquals(StaffCommandListener.MODULE, entry.module());
    }

    @Test
    void nothingIsRecordedWhenSwitchedOffForPlayersOrWithoutTheRightToUseIt() {
        type("/give Ben diamond", false, true, true);
        type("/give Ben diamond", true, false, true);
        type("/give Ben diamond", true, true, false);
        type("/spawn", true, true, true);

        assertTrue(recorded.isEmpty(), recorded.toString());
    }

    private void type(String message, boolean on, boolean staff, boolean mayUse) {
        AuditService audit = mock(AuditService.class);
        when(audit.record(any())).thenAnswer(call -> {
            recorded.add(call.getArgument(0));
            return CompletableFuture.completedFuture(null);
        });
        SettingsService settings = mock(SettingsService.class);
        when(settings.get(CoreSettings.AUDIT_STAFF_COMMANDS)).thenReturn(on);
        when(sarah.getUniqueId()).thenReturn(UUID.randomUUID());
        when(sarah.getName()).thenReturn("Sarah_K");
        when(sarah.hasPermission(anyString())).thenReturn(staff);
        when(ben.getUniqueId()).thenReturn(UUID.randomUUID());
        when(ben.getName()).thenReturn("Ben");
        when(ben.isOnline()).thenReturn(true);
        Command command = mock(Command.class);
        when(command.testPermissionSilent(sarah)).thenReturn(mayUse);
        CommandMap commands = mock(CommandMap.class);
        when(commands.getCommand(anyString())).thenReturn(command);
        PlayerCommandPreprocessEvent event = mock(PlayerCommandPreprocessEvent.class);
        when(event.getPlayer()).thenReturn(sarah);
        when(event.getMessage()).thenReturn(message);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getCommandMap).thenReturn(commands);
            bukkit.when(() -> Bukkit.getPlayerExact("Ben")).thenReturn(ben);
            new StaffCommandListener(audit, settings).onCommand(event);
        }
    }
}
