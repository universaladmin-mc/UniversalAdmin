package dev.universaladmin.modules.moderation.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentEnforcer;
import dev.universaladmin.modules.moderation.PunishmentRepository;
import dev.universaladmin.modules.moderation.PunishmentService;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.scheduler.ImmediateScheduler;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** The list of players in the network is some seconds old - whether somebody can be kicked is decided by where they are now. */
class KickActionTest {

    private static final UUID STEVE = UUID.randomUUID();
    private static final Optional<NetworkPlayer> ON_SURVIVAL = Optional.of(new NetworkPlayer(STEVE, "Steve", "survival", Instant.now()));

    private final PunishmentRepository repository = mock(PunishmentRepository.class);
    private final PunishmentEnforcer enforcer = mock(PunishmentEnforcer.class);
    private final NetworkService network = mock(NetworkService.class);
    private final KickAction action = new KickAction(new ImmediateScheduler(), new PunishmentService(repository), enforcer, network);

    @BeforeEach
    void setUp() {
        when(repository.save(any())).thenAnswer(call -> CompletableFuture.completedFuture(call.getArgument(0)));
    }

    private ActionResult<Punishment> kick(Player here) {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(STEVE)).thenReturn(here);
            return action.execute(new ActionContext(Actor.console(), Source.COMMAND), new KickInput(STEVE, "calm down")).join();
        }
    }

    private FailureReason refused() {
        FailureReason reason = assertInstanceOf(ActionResult.Failure.class, kick(null)).reason();
        verify(repository, never()).save(any());
        verify(enforcer, never()).enforce(any());
        return reason;
    }

    @Test
    void whoJustJoinedAnotherServerIsKicked() {
        when(network.player(STEVE)).thenReturn(Optional.empty());
        when(network.locate(STEVE)).thenReturn(CompletableFuture.completedFuture(ON_SURVIVAL));

        Punishment kick = assertInstanceOf(Punishment.class, assertInstanceOf(ActionResult.Success.class, kick(null)).value());

        assertEquals("Steve", kick.targetLastKnownName());
        // Wherever they are by now - also here, if they came over in the meantime.
        verify(enforcer).enforce(kick);
    }

    @Test
    void whoHasLeftTheNetworkIsNotKicked() {
        when(network.player(STEVE)).thenReturn(ON_SURVIVAL);
        when(network.locate(STEVE)).thenReturn(CompletableFuture.completedFuture(Optional.empty()));

        assertEquals(FailureReason.NOT_FOUND, refused());
    }

    @Test
    void withoutTheDatabaseNobodyIsSaidToBeKicked() {
        when(network.player(STEVE)).thenReturn(ON_SURVIVAL);
        when(network.locate(STEVE)).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("no answer")));

        assertEquals(FailureReason.INTERNAL_ERROR, refused());
    }

    @Test
    void whoIsHereIsKickedWithoutAskingTheNetwork() {
        Player steve = mock(Player.class);
        when(steve.getUniqueId()).thenReturn(STEVE);
        when(steve.getName()).thenReturn("Steve");

        assertInstanceOf(ActionResult.Success.class, kick(steve));

        verify(network, never()).locate(any(UUID.class));
    }

    /** By the nick it works; by the real name the answer has to be the one for somebody who is not here. */
    @Test
    void aNickedPlayerIsNotKickedByTheRealNameByWhoeverMayNotKnow() {
        when(network.locate(any(UUID.class))).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        try (NickedPlayer server = new NickedPlayer()) {
            KickInput input = new KickInput(server.id, "out");
            ActionResult<Punishment> hidden = action.execute(
                    new ActionContext(server.actor(server.aide), Source.COMMAND, server.byRealName()), input).join();
            assertEquals(FailureReason.NOT_FOUND, assertInstanceOf(ActionResult.Failure.class, hidden).reason());
            verify(enforcer, never()).enforce(any());
            verify(network).locate(server.id);

            ActionResult.Success<Punishment> kicked = assertInstanceOf(ActionResult.Success.class, action.execute(
                    new ActionContext(server.actor(server.aide), Source.COMMAND, server.byNick()), input).join());
            assertEquals(NickedPlayer.REAL, kicked.value().targetLastKnownName(), "on record");
            assertEquals(NickedPlayer.NICK, kicked.messageArgs().get(0));
        }
    }
}
