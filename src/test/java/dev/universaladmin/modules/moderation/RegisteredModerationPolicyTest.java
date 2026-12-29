package dev.universaladmin.modules.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.moderation.ModerationPolicy;
import dev.universaladmin.moderation.PunishmentType;
import dev.universaladmin.modules.moderation.action.BanInput;
import dev.universaladmin.modules.moderation.action.FreezeInput;
import dev.universaladmin.modules.moderation.action.IpBanInput;
import dev.universaladmin.modules.moderation.action.KickInput;
import dev.universaladmin.modules.moderation.action.ModerationActionIds;
import dev.universaladmin.modules.moderation.action.MuteInput;
import dev.universaladmin.modules.moderation.action.WarnInput;
import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

/**
 * A rank rule from an extension. Extensions start after the built-in
 * modules, so the actions exist long before the policy does.
 */
class RegisteredModerationPolicyTest {

    private final UUID admin = UUID.randomUUID();
    private final ServiceRegistry services = new ServiceRegistry();
    private final TaskScheduler scheduler = mock(TaskScheduler.class);
    private final PunishmentService punishments = mock(PunishmentService.class);
    private final ActionExecutor executor;

    RegisteredModerationPolicyTest() {
        AuditService audit = mock(AuditService.class);
        when(audit.record(any())).thenReturn(CompletableFuture.completedFuture(null));
        ActionRegistry registry = new ActionRegistry();
        ModerationModule.registerActions(registry, scheduler, punishments, mock(MessageService.class),
                new RegisteredModerationPolicy(services), new FreezeRuntimeState(), mock(VanishService.class), new GodmodeState(),
                new CollisionState(), new StaffModeState(), null, mock(StaffModeService.class), null, null, null, null);
        executor = new ActionExecutor(registry, audit, Logger.getAnonymousLogger());
    }

    private CompletableFuture<ActionResult<Object>> execute(ActionId action, Object input) {
        return executor.execute(action, new ActionContext(Actor.console(), Source.COMMAND), input);
    }

    /** Only the first step of the action: it goes on on the main thread, which there is none of here. */
    private void assertGoesAhead(ActionId action, Object input) {
        clearInvocations(scheduler);
        execute(action, input);
        verify(scheduler).runOnMainThread(any());
    }

    private void assertDenied(ActionId action, Object input) {
        ActionResult.Failure<?> failure = assertInstanceOf(ActionResult.Failure.class, execute(action, input).join());
        assertEquals(ActionResult.FailureReason.NOT_PERMITTED, failure.reason());
        assertEquals(MessageKey.of("moderation.action.policy-denied"), failure.messageKey());
    }

    @Test
    void aPolicyRegisteredAfterTheModuleStartedCountsUntilItsExtensionStops() {
        assertGoesAhead(ModerationActionIds.WARN, new WarnInput(admin, "Spam"));

        ModerationPolicy ranks = (actor, type, target) -> !target.equals(admin);
        services.register(ModerationPolicy.class, ranks);
        assertDenied(ModerationActionIds.WARN, new WarnInput(admin, "Spam"));
        assertGoesAhead(ModerationActionIds.WARN, new WarnInput(UUID.randomUUID(), "Spam"));

        services.unregister(ModerationPolicy.class, ranks);
        assertGoesAhead(ModerationActionIds.WARN, new WarnInput(admin, "Spam"));
    }

    @Test
    void everyWayToPunishAsksAndSaysWhatItIsAbout() {
        List<PunishmentType> asked = new ArrayList<>();
        services.register(ModerationPolicy.class, (actor, type, target) -> {
            asked.add(type);
            return false;
        });
        Instant later = Instant.now().plusSeconds(60);

        assertDenied(ModerationActionIds.KICK, new KickInput(admin, "Spam"));
        assertDenied(ModerationActionIds.BAN, new BanInput(admin, "Spam", null));
        assertDenied(ModerationActionIds.TEMP_BAN, new BanInput(admin, "Spam", later));
        assertDenied(ModerationActionIds.IP_BAN, new IpBanInput(admin, "Spam", null));
        assertDenied(ModerationActionIds.MUTE, new MuteInput(admin, "Spam", null));
        assertDenied(ModerationActionIds.TEMP_MUTE, new MuteInput(admin, "Spam", later));
        assertDenied(ModerationActionIds.WARN, new WarnInput(admin, "Spam"));
        assertDenied(ModerationActionIds.FREEZE, new FreezeInput(admin, "Spam"));

        assertEquals(List.of(PunishmentType.KICK, PunishmentType.BAN, PunishmentType.TEMP_BAN, PunishmentType.IP_BAN,
                PunishmentType.MUTE, PunishmentType.TEMP_MUTE, PunishmentType.WARN, PunishmentType.FREEZE), asked);
        verify(scheduler, never()).runOnMainThread(any());
        verifyNoInteractions(punishments);
    }

    /** A rule that cannot answer is not a yes. */
    @Test
    void aPolicyThatThrowsPunishesNobody() {
        services.register(ModerationPolicy.class, (actor, type, target) -> {
            throw new IllegalStateException("ranks not loaded");
        });

        assertInstanceOf(ActionResult.Failure.class, execute(ModerationActionIds.WARN, new WarnInput(admin, "Spam")).join());

        verify(scheduler, never()).runOnMainThread(any());
        verifyNoInteractions(punishments);
    }
}
