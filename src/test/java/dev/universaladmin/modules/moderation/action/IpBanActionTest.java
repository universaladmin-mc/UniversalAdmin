package dev.universaladmin.modules.moderation.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentEnforcer;
import dev.universaladmin.modules.moderation.PunishmentRepository;
import dev.universaladmin.modules.moderation.PunishmentService;
import dev.universaladmin.modules.moderation.alts.AltMatch;
import dev.universaladmin.modules.moderation.alts.AltService;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.permission.PermissionEvaluator;
import dev.universaladmin.scheduler.TaskScheduler;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** An IP ban locks out everybody at that address, so whoever may not be banned must not play from there. */
class IpBanActionTest {

    private final UUID steveId = UUID.randomUUID();
    private final UUID ownerId = UUID.randomUUID();
    private final UUID helperId = UUID.randomUUID();
    private final ActionContext helper =
            new ActionContext(Actor.player(helperId, "Helper", PermissionEvaluator.allowAll()), Source.COMMAND);
    private final PunishmentRepository repository = mock(PunishmentRepository.class);
    private final AltService alts = mock(AltService.class);
    private final NetworkService network = mock(NetworkService.class);
    private final ActionExecutor executor = new ActionExecutor(new ActionRegistry(), mock(AuditService.class), Logger.getAnonymousLogger());
    private final IpBanAction action;
    private final List<Player> online = new ArrayList<>();

    IpBanActionTest() throws Exception {
        TaskScheduler scheduler = mock(TaskScheduler.class);
        doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return null;
        }).when(scheduler).runOnMainThread(any());
        when(repository.save(any())).thenAnswer(call -> CompletableFuture.completedFuture(call.getArgument(0)));
        when(alts.accountsAt(any())).thenReturn(CompletableFuture.completedFuture(List.of()));
        executor.addGuard((context, id, target) -> ownerId.equals(target.playerId())
                ? Optional.of(ValidationError.of(ActionResult.FailureReason.NOT_PERMITTED, MessageKey.of("ranks.refused.higher"), "Olivia"))
                : Optional.empty());
        action = new IpBanAction(scheduler, new PunishmentService(repository), mock(PunishmentEnforcer.class),
                network, executor, alts);
        join(steveId, "Steve", "198.51.100.20");
    }

    private void join(UUID id, String name, String address) throws Exception {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(id);
        when(player.getName()).thenReturn(name);
        when(player.getAddress()).thenReturn(new InetSocketAddress(InetAddress.getByName(address), 25565));
        online.add(player);
    }

    private ActionResult<Punishment> ban() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(steveId)).thenReturn(online.get(0));
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(online);
            return action.execute(helper, new IpBanInput(steveId, "griefing", null)).join();
        }
    }

    private void assertRefusedWithoutAName() {
        ActionResult.Failure<?> failure = assertInstanceOf(ActionResult.Failure.class, ban());
        assertEquals("moderation.action.ipban-shared-address", failure.messageKey().value());
        assertEquals(List.of(), failure.messageArgs());
        verify(repository, never()).save(any());
    }

    @Test
    void theOwnersBrotherIsNotBannedByAddress() throws Exception {
        join(ownerId, "Olivia", "198.51.100.20");
        assertRefusedWithoutAName();
    }

    /** Whoever changed servers a moment ago is not in the list of players yet. */
    @Test
    void whoIsOnAnotherServerIsNamedWithTheServer() {
        online.set(0, null);
        when(network.player(steveId)).thenReturn(Optional.empty());
        when(network.locate(steveId)).thenReturn(CompletableFuture.completedFuture(
                Optional.of(new NetworkPlayer(steveId, "Steve", "survival", Instant.now()))));

        ActionResult.Failure<?> failure = assertInstanceOf(ActionResult.Failure.class, ban());
        assertEquals("moderation.action.ipban-other-server", failure.messageKey().value());
        assertEquals(List.of("Steve", "survival"), failure.messageArgs());
    }

    @Test
    void whoPlayedFromThereLatelyCounts() {
        when(alts.accountsAt(any())).thenReturn(CompletableFuture.completedFuture(List.of(
                new AltMatch(ownerId, "Olivia", 1, Instant.now(), false))));
        assertRefusedWithoutAName();
    }

    @Test
    void everybodyElsewhereDoesNotMatter() throws Exception {
        join(ownerId, "Olivia", "198.51.100.21");
        // Playing from the same address oneself is no reason either.
        join(helperId, "Helper", "198.51.100.20");

        ActionResult.Success<?> banned = assertInstanceOf(ActionResult.Success.class, ban());
        assertEquals("198.51.100.20", assertInstanceOf(Punishment.class, banned.value()).targetIp());
    }
}
