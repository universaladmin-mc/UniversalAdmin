package dev.universaladmin.modules.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionEvent;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.moderation.action.Lifting;
import dev.universaladmin.modules.moderation.action.ModerationActionIds;
import dev.universaladmin.modules.moderation.action.UnfreezeAction;
import dev.universaladmin.modules.moderation.action.UnfreezeInput;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.notification.DefaultStaffAlerts;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** What one server lifts, seen from another one of the network. */
class NetworkModerationBridgeTest {

    private final UUID steve = UUID.randomUUID();
    private final List<Punishment> freezes = List.of(freeze(4), freeze(5));
    private final PunishmentRepository repository = mock(PunishmentRepository.class);
    private final PunishmentService punishments = new PunishmentService(repository);
    private final NetworkService network = mock(NetworkService.class);
    private final SettingsService settings = mock(SettingsService.class);
    private final MessageService messages = RealMessages.load("en_US");
    private final FreezeRuntimeState frozen = new FreezeRuntimeState();
    private final List<String> read = new ArrayList<>();

    private Punishment freeze(long number) {
        return Punishment.issue(PunishmentType.FREEZE, steve, "Steve", null, null, "Admin", "x", null).withId(number);
    }

    @BeforeEach
    void setUp() {
        when(network.enabled()).thenReturn(true);
        when(settings.get(ModerationSettings.NOTIFY_STAFF)).thenReturn(true);
        when(repository.findById(any())).thenAnswer(call -> CompletableFuture.completedFuture(
                freezes.stream().filter(one -> call.getArgument(0).equals(one.id())).findFirst()));
        when(repository.revokeById(Mockito.anyLong(), any(), any())).thenAnswer(call -> CompletableFuture.completedFuture(
                Optional.of(freeze(call.getArgument(0)))));
    }

    /** Lifts number 4 on one server, tells the other one, and returns whether Steve is still frozen there. */
    private boolean frozenElsewhereAfterLifting(List<Punishment> left) {
        when(repository.findByQuery(any())).thenReturn(CompletableFuture.completedFuture(left));
        ActionContext admin = new ActionContext(Actor.console(), Source.COMMAND);
        ActionId id = ModerationActionIds.UNFREEZE;
        ActionResult<List<Punishment>> lifted = new UnfreezeAction(new FreezeRuntimeState(), new Lifting(punishments,
                new ActionExecutor(new ActionRegistry(), mock(AuditService.class), Logger.getAnonymousLogger())))
                .execute(admin, new UnfreezeInput(steve, 4)).join();
        NetworkModerationBridge bridge = new NetworkModerationBridge(network, punishments,
                new PunishmentEnforcer(messages, settings, network, frozen),
                new StaffPunishmentNotifier(messages, settings, new ImmediateScheduler(), new DefaultStaffAlerts(new ServiceRegistry())), new ImmediateScheduler());
        bridge.onActionEvent(new ActionEvent.Executed<>(id, admin, null, (ActionResult.Success<List<Punishment>>) lifted));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> sent = ArgumentCaptor.forClass(Map.class);
        verify(network).publish(eq(NetworkModerationBridge.TOPIC), sent.capture());

        Player helper = mock(Player.class);
        when(helper.getUniqueId()).thenReturn(UUID.randomUUID());
        when(helper.locale()).thenReturn(Locale.US);
        when(helper.hasPermission(ModerationPermissions.NOTIFY.value())).thenReturn(true);
        Mockito.doAnswer(call -> read.add(PlainTextComponentSerializer.plainText().serialize(call.getArgument(0))))
                .when(helper).sendMessage(any(Component.class));
        frozen.setFrozen(steve, true);
        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(helper));
            bridge.onMessage(new NetworkMessage(NetworkModerationBridge.TOPIC, "lobby", sent.getValue(), Instant.now()));
        }
        return frozen.isFrozen(steve);
    }

    @Test
    void aFreezeThatIsLiftedEndsEverywhere() {
        assertFalse(frozenElsewhereAfterLifting(List.of()));
        assertEquals(List.of("[lobby] [Staff] CONSOLE unfroze Steve #4"), read);
    }

    @Test
    void anotherFreezeGoesOnEverywhere() {
        assertTrue(frozenElsewhereAfterLifting(List.of(freezes.get(1))));
        assertEquals(List.of("[lobby] [Staff] CONSOLE lifted a freeze of Steve (still frozen) #4"), read);
    }
}
