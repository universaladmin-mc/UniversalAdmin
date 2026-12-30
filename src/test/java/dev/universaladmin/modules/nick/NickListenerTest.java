package dev.universaladmin.modules.nick;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.login.LoginGuard;
import dev.universaladmin.modules.nick.action.NickActions;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.status.Nicks;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Somebody joins who is really called what somebody else calls themselves. */
class NickListenerTest {

    private final NickedPlayer server = new NickedPlayer();
    private final ActionExecutor actions = mock(ActionExecutor.class);
    private final NickListener listener = new NickListener(mock(NickService.class), new NickRuntimeState(),
            server.services.require(Nicks.class), mock(NetworkService.class), actions, RealMessages.load("en_US"), mock(LoginGuard.class));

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

    @Test
    void nobodyElseEndsANick() {
        joins(UUID.randomUUID(), "Steve");
        joins(server.id, NickedPlayer.NICK);

        verify(actions, never()).execute(any(), any(), any());
    }
}
