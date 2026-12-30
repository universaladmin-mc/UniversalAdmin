package dev.universaladmin.modules.nick.action;

import static dev.universaladmin.core.NickedPlayer.NICK;
import static dev.universaladmin.core.NickedPlayer.REAL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.nick.NickRecord;
import dev.universaladmin.modules.nick.NickService;
import dev.universaladmin.modules.nick.NickSettings;
import dev.universaladmin.modules.nick.SkinSource;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.status.Nicks;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the answers to {@code /nick} and {@code /unnick} give away about others. */
class NickActionsTest {

    private final NickedPlayer server = new NickedPlayer();
    private final NickService service = mock(NickService.class);
    private final SettingsService settings = mock(SettingsService.class);
    private final NickRecord nick = new NickRecord(server.id, REAL, NICK, null, Instant.now());

    @BeforeEach
    void theirs() {
        when(service.restoreOnRejoin()).thenReturn(true);
        when(service.takeOff(server.player)).thenReturn(Optional.of(nick));
        when(service.stored(any())).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        when(service.stored(server.id)).thenReturn(CompletableFuture.completedFuture(Optional.of(nick)));
        when(service.delete(any())).thenReturn(CompletableFuture.completedFuture(null));
        when(settings.get(NickSettings.ALLOW_KNOWN_NAMES)).thenReturn(false);
        OfflinePlayer gone = mock(OfflinePlayer.class);
        when(gone.getUniqueId()).thenReturn(UUID.randomUUID());
        when(gone.getName()).thenReturn("Gone");
        when(gone.hasPlayedBefore()).thenReturn(true);
        server.bukkit.when(() -> Bukkit.getOfflinePlayerIfCached("Gone")).thenReturn(gone);
    }

    @AfterEach
    void close() {
        server.close();
    }

    private String nicking(Player who, String name) {
        NickActions.SetNick action = new NickActions.SetNick(service, server.services.require(Nicks.class), mock(SkinSource.class), settings,
                mock(NetworkService.class), new ImmediateScheduler(), Optional::empty, new Random());
        return answer(action.execute(new ActionContext(server.actor(who), Source.COMMAND),
                new NickInput(who.getUniqueId(), who.getName(), name, NickInput.Skin.own())), name);
    }

    /** @param asked the name that was typed */
    private String unnicking(Actor actor, String asked) {
        NickActions.ClearNick action = new NickActions.ClearNick(service, RealMessages.load("en_US"), new ImmediateScheduler());
        return answer(action.execute(new ActionContext(actor, Source.COMMAND, new PlayerRef(server.id, asked)), server.byRealName()), asked);
    }

    private static String answer(CompletableFuture<ActionResult<NickRecord>> result, String typed) {
        return switch (result.join()) {
            case ActionResult.Failure<NickRecord> failure -> {
                assertEquals(List.of(typed), failure.messageArgs());
                yield failure.messageKey().value();
            }
            case ActionResult.Success<NickRecord> success -> success.messageKey().value() + " " + success.messageArgs();
        };
    }

    /** Trying out names must not find out who is behind one, or who is vanished. */
    @Test
    void aRealNameGetsTheSameAnswerWhereverItsOwnerIs() {
        String gone = nicking(server.aide, "Gone");
        assertEquals("nick.name-known", gone);
        assertEquals(gone, nicking(server.aide, REAL), "here behind a nick");
        assertEquals("nick.name-in-use", nicking(server.aide, "Lead"));

        when(server.aide.canSee(server.lead)).thenReturn(false);
        assertEquals(gone, nicking(server.aide, "Lead"), "vanished");
    }

    @Test
    void aNickGetsTheSameAnswerWhetherItsOwnerIsVanishedOrGone() {
        assertEquals("nick.name-in-use", nicking(server.aide, NICK));

        when(server.aide.canSee(server.player)).thenReturn(false);
        String vanished = nicking(server.aide, NICK);
        server.left();
        when(service.storedByName(NICK)).thenReturn(CompletableFuture.completedFuture(Optional.of(nick)));

        assertEquals("nick.name-reserved", vanished);
        assertEquals(vanished, nicking(server.aide, NICK));
    }

    @Test
    void whoMayNotKnowEndsANickByTheNickAndReadsNothingElse() {
        assertEquals("nick.cleared-nick [" + NICK + "]", unnicking(server.actor(server.aide), NICK));
        verify(service).delete(server.id);
    }

    /** "Juniper_V is not nicked", as for everybody else. */
    @Test
    void theRealNameTriedOutEndsNothing() {
        assertEquals("nick.not-nicked-other", unnicking(server.actor(server.aide), REAL));
        verify(service, never()).takeOff(any());
        verify(service, never()).delete(any());
    }

    @Test
    void whoMayKnowUsesEitherNameAndReadsBoth() {
        assertEquals("nick.cleared-other [" + NICK + ", " + REAL + "]", unnicking(server.actor(server.lead), REAL));
        assertEquals("nick.cleared-other [" + NICK + ", " + REAL + "]", unnicking(Actor.console(), NICK));
        assertEquals("nick.cleared [" + NICK + "]", unnicking(server.actor(server.player), REAL));
    }

    /** That somebody is vanished must not be told by the way their nick ends. */
    @Test
    void whetherTheyAreVanishedOrGoneMakesNoDifference() {
        when(server.aide.canSee(server.player)).thenReturn(false);
        String vanished = unnicking(server.actor(server.aide), NICK);
        String vanishedByName = unnicking(server.actor(server.aide), REAL);
        server.left();

        assertEquals(vanished, unnicking(server.actor(server.aide), NICK));
        assertEquals(vanishedByName, unnicking(server.actor(server.aide), REAL));
    }
}
