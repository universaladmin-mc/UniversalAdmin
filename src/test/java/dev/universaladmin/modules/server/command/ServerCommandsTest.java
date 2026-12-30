package dev.universaladmin.modules.server.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atMost;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.modules.server.MaintenanceScope;
import dev.universaladmin.modules.server.MaintenanceService;
import dev.universaladmin.modules.server.MaintenanceState;
import dev.universaladmin.modules.server.action.AllowedPlayersInput;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** {@code /admin server restart 5m Update}: a time is a time, every other word starts the reason. */
class ServerCommandsTest {

    @Test
    void aTimeIsRecognised() {
        assertEquals(Optional.of(Duration.ofMinutes(5)), ServerCommands.ServerControl.time("5m"));
        assertEquals(Optional.of(Duration.ofSeconds(90)), ServerCommands.ServerControl.time("1m30s"));
        assertEquals(Optional.of(Duration.ZERO), ServerCommands.ServerControl.time("NOW"));
    }

    /** The list is one of accounts: somebody else's nick must not cost the one of that name their place, or two people at once. */
    @Test
    void whoeverIsOnTheListByThatNameComesOffIt() {
        assertEquals(Set.of("juniper_v"), left("thistle", "juniper_v", "thistle"));
        assertEquals(Set.of("alex"), left("Thistle", "juniper_v", "alex"));
        assertEquals(Set.of("thistle"), left("Juniper_V", "juniper_v", "thistle"));
        assertEquals(Set.of("alex"), left("Steve", "alex"));
    }

    /** Who is still on the list after {@code /admin maintenance deny}. */
    private static Set<String> left(String denied, String... allowed) {
        try (NickedPlayer server = new NickedPlayer()) {
            MaintenanceState state = new MaintenanceState(false, null, null, Set.of(allowed), Instant.EPOCH, null);
            MaintenanceService maintenance = mock(MaintenanceService.class);
            when(maintenance.current(MaintenanceScope.SERVER)).thenReturn(state);
            CommandInvocation invocation = mock(CommandInvocation.class);
            when(invocation.sender()).thenReturn(server.aide);
            when(invocation.args()).thenReturn(List.of("deny", denied));
            when(invocation.arg(0)).thenReturn(Optional.of("deny"));
            when(invocation.argCount()).thenReturn(2);

            new ServerCommands.Maintenance(maintenance).execute(invocation);

            ArgumentCaptor<AllowedPlayersInput> input = ArgumentCaptor.forClass(AllowedPlayersInput.class);
            verify(invocation, atMost(1)).run(any(), input.capture(), any(), any());
            Set<String> left = new HashSet<>(state.allowedPlayers());
            input.getAllValues().forEach(edit -> left.removeIf(name -> edit.shown().contains(name) && !edit.wanted().contains(name)));
            return left;
        }
    }

    @Test
    void aReasonIsNot() {
        for (String word : new String[] {"Update", "5", "0s", "permanent", "m", "2nd", ""}) {
            assertEquals(Optional.empty(), ServerCommands.ServerControl.time(word), word);
        }
    }
}
