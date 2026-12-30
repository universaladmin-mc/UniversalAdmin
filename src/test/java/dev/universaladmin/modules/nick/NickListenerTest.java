package dev.universaladmin.modules.nick;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.destroystokyo.paper.event.player.PlayerAdvancementCriterionGrantEvent;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.login.LoginGuard;
import dev.universaladmin.modules.nick.action.NickActions;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.status.Nicks;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.advancement.Advancement;
import org.bukkit.entity.Player;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Somebody joins who is really called what somebody else calls themselves. */
class NickListenerTest {

    private final NickedPlayer server = new NickedPlayer();
    private final ActionExecutor actions = mock(ActionExecutor.class);
    private final NickService nicks = mock(NickService.class);
    private final NetworkService network = mock(NetworkService.class);
    private final LoginGuard guard = mock(LoginGuard.class);
    private final NickListener listener = new NickListener(nicks, new NickRuntimeState(),
            server.services.require(Nicks.class), network, actions, RealMessages.load("en_US"), guard);

    @AfterEach
    void close() {
        server.close();
    }

    private static Player person(UUID id, String name, List<String> told) {
        Player person = mock(Player.class);
        when(person.getUniqueId()).thenReturn(id);
        when(person.getName()).thenReturn(name);
        when(person.locale()).thenReturn(Locale.US);
        doAnswer(call -> told.add(PlainTextComponentSerializer.plainText().serialize(call.getArgument(0))))
                .when(person).sendMessage(any(Component.class));
        return person;
    }

    private AsyncPlayerPreLoginEvent login() {
        AsyncPlayerPreLoginEvent event = mock(AsyncPlayerPreLoginEvent.class);
        when(event.getUniqueId()).thenReturn(server.id);
        when(event.getName()).thenReturn(NickedPlayer.REAL);
        when(event.getLoginResult()).thenReturn(AsyncPlayerPreLoginEvent.Result.ALLOWED);
        return event;
    }

    private List<String> joins(UUID id, String name) {
        List<String> told = new ArrayList<>();
        listener.onJoin(new PlayerJoinEvent(person(id, name, told), Component.empty()));
        return told;
    }

    @Test
    void theyTakeTheirNameBack() {
        assertEquals(List.of(), joins(UUID.randomUUID(), "thistle"));

        verify(actions).execute(eq(NickActions.CLEAR), any(), eq(server.byRealName()));
        server.unnicked();
        assertEquals(List.of(), joins(server.id, NickedPlayer.REAL), "they were told when it happened");
    }

    /** Both would be known by that name, and whoever is punished by it might be the wrong one. */
    @Test
    void alsoFromSomebodyWhoIsNotHere() {
        server.left();
        joins(UUID.randomUUID(), "Thistle");

        verify(actions).execute(eq(NickActions.CLEAR), any(), eq(server.byRealName()));

        server.unnicked();
        List<String> told = joins(server.id, NickedPlayer.REAL);
        assertEquals(1, told.size(), "or they would take themselves for nicked");
        assertEquals(true, told.getFirst().contains("Thistle"), told.getFirst());
        assertEquals(List.of(), joins(server.id, NickedPlayer.REAL), "once");
    }

    /**
     * Within seconds of coming to the other server: what this one knows of the
     * network is older than that, and without the permission here the nick
     * would end - in front of everybody.
     */
    @Test
    void whoComesFromAnotherServerKeepsTheNickHoweverQuicklyTheyDo() throws Exception {
        NickRecord nick = new NickRecord(server.id, NickedPlayer.REAL, NickedPlayer.NICK, null, Instant.EPOCH);
        server.left();
        when(guard.await(any())).thenAnswer(call -> call.<CompletableFuture<?>>getArgument(0).join());
        when(nicks.stored(server.id)).thenReturn(CompletableFuture.completedFuture(Optional.of(nick)));
        when(network.enabled()).thenReturn(true);
        when(network.serverName()).thenReturn("lobby");
        when(network.player(server.id)).thenReturn(Optional.empty());
        when(network.locate(server.id)).thenReturn(CompletableFuture.completedFuture(
                Optional.of(new NetworkPlayer(server.id, NickedPlayer.NICK, "survival", Instant.EPOCH))));

        listener.onPreLogin(login());

        assertEquals(List.of(), joins(server.id, NickedPlayer.REAL));
        verify(nicks).wear(any(), eq(nick));
        verify(nicks, never()).delete(any());
    }

    @Test
    void whoComesFromNowhereAndHasNoPermissionLosesTheNick() throws Exception {
        NickRecord nick = new NickRecord(server.id, NickedPlayer.REAL, NickedPlayer.NICK, null, Instant.EPOCH);
        server.left();
        when(guard.await(any())).thenAnswer(call -> call.<CompletableFuture<?>>getArgument(0).join());
        when(nicks.stored(server.id)).thenReturn(CompletableFuture.completedFuture(Optional.of(nick)));
        when(nicks.restoreOnRejoin()).thenReturn(true);
        when(network.enabled()).thenReturn(true);
        when(network.player(server.id)).thenReturn(Optional.empty());
        when(network.locate(server.id)).thenReturn(CompletableFuture.completedFuture(Optional.empty()));

        listener.onPreLogin(login());

        assertEquals(1, joins(server.id, NickedPlayer.REAL).size(), "and is told");
        verify(nicks, never()).wear(any(), any());
        verify(nicks).delete(server.id);
    }

    /** "Boris_V has made the advancement [We Need to Go Deeper]", because they respawned in the Nether. */
    @Test
    void anAdvancementDuringARespawnIsMadeByTheNick() {
        listener.onCriterion(new PlayerAdvancementCriterionGrantEvent(server.player, mock(Advancement.class), "entered_nether"));

        verify(nicks).respawned(server.player);
    }

    @Test
    void nobodyElseEndsANick() {
        joins(UUID.randomUUID(), "Steve");
        joins(server.id, NickedPlayer.NICK);

        verify(actions, never()).execute(any(), any(), any());
    }
}
