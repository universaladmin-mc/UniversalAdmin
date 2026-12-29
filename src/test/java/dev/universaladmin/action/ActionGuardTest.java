package dev.universaladmin.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.audit.AuditService;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.permission.PermissionEvaluator;
import dev.universaladmin.permission.PermissionNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

/** Who may act against whom: a guard is asked about every action against a player, in one place. */
class ActionGuardTest {

    private static final ActionId ID = ActionId.core("test.clear-inventory");
    private static final MessageKey TOO_HIGH = MessageKey.of("ranks.too-high");

    private final UUID helper = UUID.randomUUID();
    private final UUID owner = UUID.randomUUID();
    private final Actor player = Actor.player(helper, "Helper", PermissionEvaluator.allowAll());
    private final ActionRegistry registry = new ActionRegistry();
    private final Logger logger = Logger.getAnonymousLogger();
    private final List<LogRecord> log = new ArrayList<>();
    private final List<UUID> done = new ArrayList<>();
    private final List<ActionTarget> asked = new ArrayList<>();
    private final ActionExecutor executor;

    ActionGuardTest() {
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                log.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        AuditService audit = mock(AuditService.class);
        when(audit.record(any())).thenReturn(CompletableFuture.completedFuture(null));
        executor = new ActionExecutor(registry, audit, logger);
    }

    /** Like a rank rule: nobody touches the owner. */
    private Optional<ValidationError> protectOwner(ActionContext context, ActionId action, ActionTarget target) {
        asked.add(target);
        return owner.equals(target.playerId())
                ? Optional.of(ValidationError.of(ActionResult.FailureReason.NOT_PERMITTED, TOO_HIGH, target.displayName()))
                : Optional.empty();
    }

    private void register(UnaryOperator<ActionDefinition.Builder<UUID, UUID>> how) {
        registry.register(how.apply(ActionDefinition.builder(new Clear())
                .target(id -> Optional.of(ActionTarget.player(id, "Somebody")))).build());
    }

    private ActionResult<UUID> run(Actor actor, UUID target) {
        return executor.<UUID, UUID>execute(ID, new ActionContext(actor, Source.COMMAND), target).join();
    }

    private void assertRefused(ActionResult<?> result) {
        ActionResult.Failure<?> failure = assertInstanceOf(ActionResult.Failure.class, result);
        assertEquals(ActionResult.FailureReason.NOT_PERMITTED, failure.reason());
        assertEquals(TOO_HIGH, failure.messageKey());
        assertEquals(List.of("Somebody"), failure.messageArgs());
    }

    private static void assertDone(ActionResult<?> result) {
        assertInstanceOf(ActionResult.Success.class, result);
    }

    @Test
    void anObjectionKeepsTheActionFromHappeningAndSaysWhy() {
        register(definition -> definition);
        List<ActionEvent> events = new ArrayList<>();
        executor.subscribe(events::add);
        executor.addGuard(this::protectOwner);

        assertRefused(run(player, owner));
        assertEquals(List.of(), done);
        assertInstanceOf(ActionEvent.Failed.class, events.get(1));

        UUID somebody = UUID.randomUUID();
        assertDone(run(player, somebody));
        assertEquals(List.of(somebody), done);
    }

    /** Nobody locks themselves out, and "the same rank" is no reason against healing yourself. */
    @Test
    void theConsoleThePluginAndTheTargetThemselvesAreNotAsked() {
        register(definition -> definition);
        executor.addGuard(this::protectOwner);

        assertDone(run(Actor.console(), owner));
        assertDone(run(Actor.system("clean-up"), owner));
        assertDone(run(Actor.player(owner, "Owner", PermissionEvaluator.allowAll()), owner));

        assertEquals(List.of(), asked);
    }

    /** No player id either, but not the console. */
    @Test
    void somebodyOnDiscordIsAsked() {
        register(definition -> definition);
        executor.addGuard(this::protectOwner);

        assertRefused(run(Actor.remote("Discord:Helper", PermissionEvaluator.allowAll()), owner));
    }

    /** A rule that punishes by itself decides about people, unlike the plugin tidying up. */
    @Test
    void aRuleThatActsByItselfIsAsked() {
        register(definition -> definition.permission(PermissionNode.core("test")));
        executor.addGuard(this::protectOwner);

        assertRefused(run(Actor.automatic("Chat protection"), owner));
        assertDone(run(Actor.automatic("Chat protection"), UUID.randomUUID()));
    }

    @Test
    void withoutThePermissionNoGuardIsAsked() {
        register(definition -> definition.permission(PermissionNode.core("test")));
        executor.addGuard(this::protectOwner);

        ActionResult.Failure<?> failure = assertInstanceOf(ActionResult.Failure.class,
                run(Actor.player(helper, "Helper", node -> false), owner));

        assertEquals(ActionResult.FailureReason.NOT_PERMITTED, failure.reason());
        assertEquals(List.of(), asked);
    }

    @Test
    void everyGuardHasASayAndTheFirstObjectionCounts() {
        register(definition -> definition);
        executor.addGuard((context, action, target) -> Optional.empty());
        executor.addGuard(this::protectOwner);
        executor.addGuard((context, action, target) -> {
            throw new AssertionError("asked although somebody objected");
        });

        assertRefused(run(player, owner));
    }

    /** Built against another version of the API, it fails with an Error. */
    @Test
    void aGuardThatCannotAnswerIsNotAYes() {
        register(definition -> definition);
        ActionGuard broken = (context, action, target) -> {
            throw new IllegalStateException("ranks not loaded");
        };
        executor.addGuard(broken);
        assertInstanceOf(ActionResult.Failure.class, run(player, owner));
        executor.removeGuard(broken);
        executor.addGuard((context, action, target) -> {
            throw new NoSuchMethodError("dev.universaladmin.SomethingRemoved");
        });
        assertInstanceOf(ActionResult.Failure.class, run(player, owner));

        assertEquals(List.of(), done);
        assertEquals(2, log.size());
    }

    @Test
    void anActionSaysWhomItIsDoneTo() {
        executor.addGuard(this::protectOwner);

        register(ActionDefinition.Builder::affectsNobody);
        assertDone(run(player, owner));

        registry.unregister(ID);
        register(definition -> definition.target(id -> Optional.of(ActionTarget.of("world", "world", "world"))));
        assertDone(run(player, owner));
        assertEquals(List.of(), asked);

        registry.unregister(ID);
        register(definition -> definition.target(id -> Optional.empty())
                .affects(id -> Optional.of(ActionTarget.player(id, "Somebody"))));
        assertRefused(run(player, owner));
    }

    /** An extension compiled before there were guards. */
    @Test
    void aDefinitionOfAnOlderExtensionIsDoneToItsTarget() {
        registry.register(new ActionDefinition<>(new Clear(), null, ActionValidator.none(),
                id -> Optional.of(ActionTarget.player(id, "Somebody")), SelfTargetPolicy.ALLOWED, () -> true, "old", true, false,
                id -> "", (id, result) -> AuditDetails.EMPTY));
        executor.addGuard(this::protectOwner);

        assertRefused(run(player, owner));
    }

    /** Worked before there were guards: {@code null} instead of no target, a player known only by name. */
    @Test
    void aTargetThatIsNotQuiteRightIsNoReasonToFail() {
        ActionTarget nameOnly = new ActionTarget(ActionTarget.PLAYER_TYPE, null, "Somebody");
        for (boolean guarded : List.of(false, true)) {
            if (guarded) {
                executor.addGuard(this::protectOwner);
            }
            register(definition -> definition.target(id -> null));
            assertDone(run(player, owner));
            registry.unregister(ID);
            register(definition -> definition.target(id -> Optional.of(nameOnly)));
            assertDone(run(player, owner));
            registry.unregister(ID);
        }
        assertEquals(List.of(nameOnly), asked);
    }

    /** Nobody is asked about the console, so whom the action affects does not matter either. */
    @Test
    void aMistakeInTheTargetDoesNotStopTheConsole() {
        register(definition -> definition.affects(id -> {
            throw new IllegalStateException("a mistake in the extension");
        }));
        executor.addGuard(this::protectOwner);

        assertDone(run(Actor.console(), owner));
        assertInstanceOf(ActionResult.Failure.class, run(player, owner));
    }

    @Test
    void undoingIsDoneToThemToo() {
        register(definition -> definition);
        executor.addGuard(this::protectOwner);

        assertRefused(executor.<UUID, UUID>undo(ID, new ActionContext(player, Source.COMMAND), owner, owner).join());
        assertDone(executor.<UUID, UUID>undo(ID, new ActionContext(player, Source.COMMAND), helper, helper).join());
    }

    /** Lifting a ban is done to the banned player, but it is the issuer's decision that it undoes. */
    @Test
    void whoseDecisionIsUndoneIsAQuestionOfItsOwn() {
        ActionContext context = new ActionContext(player, Source.COMMAND);
        ActionTarget issuer = ActionTarget.player(owner, "Owner");
        executor.addGuard(this::protectOwner);
        assertEquals(Optional.empty(), executor.undoObjection(context, ID, issuer), "a guard that says nothing about it has no objection");

        executor.addGuard(new ActionGuard() {
            @Override
            public Optional<ValidationError> check(ActionContext context, ActionId action, ActionTarget target) {
                return Optional.empty();
            }

            @Override
            public Optional<ValidationError> checkUndo(ActionContext context, ActionId action, ActionTarget issuer) {
                return Optional.of(ValidationError.of(ActionResult.FailureReason.NOT_PERMITTED, TOO_HIGH));
            }
        });
        assertEquals(TOO_HIGH, executor.undoObjection(context, ID, issuer).orElseThrow().messageKey());
        assertEquals(Optional.empty(), executor.undoObjection(new ActionContext(Actor.console(), Source.COMMAND), ID, issuer));
        assertEquals(Optional.empty(), executor.undoObjection(
                new ActionContext(Actor.player(owner, "Owner", PermissionEvaluator.allowAll()), Source.COMMAND), ID, issuer),
                "everybody may take back what they did themselves");
    }

    private final class Clear implements ReversibleAction<UUID, UUID> {

        @Override
        public ActionId id() {
            return ID;
        }

        @Override
        public CompletableFuture<ActionResult<UUID>> execute(ActionContext context, UUID input) {
            done.add(input);
            return CompletableFuture.completedFuture(ActionResult.success(input));
        }

        @Override
        public CompletableFuture<ActionResult<Void>> undo(ActionContext context, UUID input, UUID result) {
            return CompletableFuture.completedFuture(ActionResult.success(null));
        }
    }
}
