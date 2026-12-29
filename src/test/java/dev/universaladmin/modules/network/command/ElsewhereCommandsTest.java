package dev.universaladmin.modules.network.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.command.AdminCommand;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.network.action.NetworkActions;
import dev.universaladmin.modules.players.PlayerService;
import dev.universaladmin.modules.players.command.PlayerCommands;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.permission.PermissionEvaluator;
import dev.universaladmin.scheduler.ImmediateScheduler;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** {@code /admin find}, {@code tp} and {@code tphere} for somebody the list of players does not know yet. */
class ElsewhereCommandsTest {

    private final NetworkService network = mock(NetworkService.class);
    private final ActionExecutor executor = mock(ActionExecutor.class);
    private final Player staff = mock(Player.class);
    private final List<String> answers = new ArrayList<>();
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        bukkit = mockStatic(Bukkit.class);
        when(staff.getUniqueId()).thenReturn(UUID.randomUUID());
        when(staff.locale()).thenReturn(Locale.US);
        doAnswer(message -> answers.add(PlainTextComponentSerializer.plainText().serialize(message.getArgument(0))))
                .when(staff).sendMessage(any(Component.class));
        when(executor.execute(any(), any(), any())).thenReturn(CompletableFuture.completedFuture(ActionResult.success(null)));
        when(network.enabled()).thenReturn(true);
        when(network.serverName()).thenReturn("lobby");
        when(network.player("Steve")).thenReturn(Optional.empty());
        // Reading where everybody is brings the list up to date.
        when(network.locate("Steve")).thenAnswer(call -> {
            Optional<NetworkPlayer> found = Optional.of(new NetworkPlayer(UUID.randomUUID(), "Steve", "survival", Instant.now()));
            when(network.player("Steve")).thenReturn(found);
            return CompletableFuture.completedFuture(found);
        });
        when(network.player("Alex")).thenReturn(Optional.empty());
        when(network.locate("Alex")).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    private void run(String name, String player) {
        AdminCommand command = Stream.concat(NetworkCommands.all(network).stream(), PlayerCommands.all(
                        mock(PlayerService.class), () -> null, RealMessages.load("en_US"), network).stream())
                .filter(candidate -> candidate.name().equals(name)).findFirst().orElseThrow();
        command.execute(new CommandInvocation(staff, Actor.player(staff.getUniqueId(), "Mod", PermissionEvaluator.allowAll()),
                "admin " + name, List.of(player), new CommandInvocation.CommandEnvironment(
                        RealMessages.load("en_US"), executor, new ImmediateScheduler(), Logger.getAnonymousLogger())));
    }

    @Test
    void whoJustChangedServersIsGoneToAndBrought() {
        run("tp", "Steve");
        verify(executor).execute(eq(NetworkActions.GOTO), any(), eq("Steve"));

        when(network.player("Steve")).thenReturn(Optional.empty());
        run("tphere", "Steve");
        verify(executor).execute(eq(NetworkActions.BRING), any(), eq("Steve"));
    }

    @Test
    void whoJustChangedServersIsFound() {
        run("find", "Steve");

        assertEquals(1, answers.size());
        assertTrue(answers.getFirst().contains("survival"), answers::toString);
    }

    @Test
    void whoIsNowhereIsSaidToBeOffline() {
        run("tp", "Alex");
        run("tphere", "Alex");
        run("find", "Alex");

        verify(executor, never()).execute(any(), any(), any());
        assertEquals(3, answers.size());
        assertTrue(answers.stream().allMatch(answer -> answer.contains("Alex")), answers::toString);
    }
}
