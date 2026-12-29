package dev.universaladmin.modules.moderation.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionGuard;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.moderation.FreezeRuntimeState;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentQuery;
import dev.universaladmin.modules.moderation.PunishmentRepository;
import dev.universaladmin.modules.moderation.PunishmentService;
import dev.universaladmin.modules.moderation.PunishmentType;
import dev.universaladmin.permission.PermissionEvaluator;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

/** What a higher rank decided stays, whichever way somebody tries to lift it. */
class LiftingTest {

    private static final MessageKey TOO_HIGH = MessageKey.of("ranks.refused.undo");

    private final UUID steve = UUID.randomUUID();
    private final UUID admin = UUID.randomUUID();
    private final UUID colleague = UUID.randomUUID();
    private final ActionContext moderator =
            new ActionContext(Actor.player(UUID.randomUUID(), "Mia", PermissionEvaluator.allowAll()), Source.COMMAND);
    private final List<Punishment> inForce = new ArrayList<>();
    private final PunishmentRepository repository = mock(PunishmentRepository.class);
    private final PunishmentService punishments = new PunishmentService(repository);
    private final ActionExecutor executor = new ActionExecutor(new ActionRegistry(), mock(AuditService.class), Logger.getAnonymousLogger());
    private final Lifting lifting = new Lifting(punishments, executor);

    LiftingTest() {
        when(repository.findByQuery(any())).thenAnswer(call -> {
            PunishmentQuery query = call.getArgument(0);
            return CompletableFuture.completedFuture(inForce.stream().filter(one -> query.types().contains(one.type())).toList());
        });
        when(repository.findById(any())).thenAnswer(call -> CompletableFuture.completedFuture(inForce.stream().findFirst()));
        when(repository.revokeActiveByTarget(any(), any(), any(), any())).thenAnswer(call -> {
            Set<PunishmentType> types = call.getArgument(1);
            return CompletableFuture.completedFuture(inForce.stream().filter(one -> types.contains(one.type())).toList());
        });
        when(repository.revokeById(anyLong(), any(), any()))
                .thenAnswer(call -> CompletableFuture.completedFuture(inForce.stream().findFirst()));
        executor.addGuard(new ActionGuard() {
            @Override
            public Optional<ValidationError> check(ActionContext context, ActionId action, ActionTarget target) {
                return Optional.empty();
            }

            @Override
            public Optional<ValidationError> checkUndo(ActionContext context, ActionId action, ActionTarget issuer) {
                return admin.equals(issuer.playerId())
                        ? Optional.of(ValidationError.of(ActionResult.FailureReason.NOT_PERMITTED, TOO_HIGH, issuer.displayName()))
                        : Optional.empty();
            }
        });
    }

    private void issued(PunishmentType type, UUID by, String name) {
        inForce.add(Punishment.issue(type, steve, "Steve", null, by, name, "griefing", null));
    }

    private <I, R> ActionResult<R> run(Action<I, R> action, I input) {
        return action.execute(moderator, input).join();
    }

    private void assertRefused(ActionResult<?> result) {
        ActionResult.Failure<?> failure = assertInstanceOf(ActionResult.Failure.class, result);
        assertEquals(TOO_HIGH, failure.messageKey());
        assertEquals(List.of("Alice"), failure.messageArgs());
        verify(repository, never()).revokeActiveByTarget(any(), any(), any(), any());
        verify(repository, never()).revokeById(anyLong(), any(), any());
    }

    @Test
    void aBan() {
        issued(PunishmentType.IP_BAN, admin, "Alice");
        assertRefused(run(new UnbanAction(punishments, lifting), new UnbanInput(steve)));
    }

    @Test
    void aMute() {
        issued(PunishmentType.TEMP_MUTE, admin, "Alice");
        assertRefused(run(new UnmuteAction(punishments, lifting), new UnmuteInput(steve)));
    }

    @Test
    void aFreeze() {
        issued(PunishmentType.FREEZE, admin, "Alice");
        assertRefused(run(new UnfreezeAction(punishments, mock(FreezeRuntimeState.class), lifting), new UnfreezeInput(steve)));
    }

    @Test
    void aWarning() {
        issued(PunishmentType.WARN, admin, "Alice");
        assertRefused(run(new RemoveWarnAction(punishments, lifting), new RemoveWarnInput(1, steve)));
    }

    /** Lifting takes everything of that kind, so one of them is enough. */
    @Test
    void oneOfSeveralIsEnough() {
        issued(PunishmentType.TEMP_BAN, colleague, "Ben");
        issued(PunishmentType.BAN, admin, "Alice");
        assertRefused(run(new UnbanAction(punishments, lifting), new UnbanInput(steve)));
    }

    @Test
    void whatAColleagueOrTheConsoleDecidedIsLifted() {
        issued(PunishmentType.BAN, colleague, "Ben");
        issued(PunishmentType.BAN, null, "CONSOLE");
        // Another kind is none of an unban's business.
        issued(PunishmentType.MUTE, admin, "Alice");

        assertInstanceOf(ActionResult.Success.class, run(new UnbanAction(punishments, lifting), new UnbanInput(steve)));
        verify(repository).revokeActiveByTarget(eq(steve), eq(PunishmentService.BANS), any(), eq("Mia"));
    }

    @Test
    void theConsoleLiftsEverything() {
        issued(PunishmentType.BAN, admin, "Alice");

        assertInstanceOf(ActionResult.Success.class, new UnbanAction(punishments, lifting)
                .execute(new ActionContext(Actor.console(), Source.COMMAND), new UnbanInput(steve)).join());
    }
}
