package dev.universaladmin.modules.moderation.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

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
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.moderation.FreezeRuntimeState;
import dev.universaladmin.modules.moderation.ModerationPunishmentIndexMigration;
import dev.universaladmin.modules.moderation.ModerationPunishmentMigration;
import dev.universaladmin.modules.moderation.MuteKindMigration;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentService;
import dev.universaladmin.modules.moderation.PunishmentTemplateMigration;
import dev.universaladmin.modules.moderation.PunishmentType;
import dev.universaladmin.modules.moderation.jdbc.JdbcPunishmentRepository;
import dev.universaladmin.permission.PermissionEvaluator;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.status.MuteKind;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The number of a punishment lifts that one and leaves the others of the player alone - with a real SQLite file. */
class LiftByNumberTest {

    private static final MessageKey TOO_HIGH = MessageKey.of("ranks.refused.undo");

    private final UUID steve = UUID.randomUUID();
    private final UUID owner = UUID.randomUUID();
    private final ActionContext moderator =
            new ActionContext(Actor.player(UUID.randomUUID(), "Mia", PermissionEvaluator.allowAll()), Source.COMMAND);
    private final FreezeRuntimeState frozen = new FreezeRuntimeState();

    @TempDir
    private Path dir;
    private DataSource dataSource;
    private PunishmentService punishments;
    private Lifting lifting;

    @BeforeEach
    void setUp() {
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("punishments.db"), dir);
        MigrationRunner migrations = new MigrationRunner(dataSource, Logger.getAnonymousLogger());
        Stream.of(new ModerationPunishmentMigration(), new ModerationPunishmentIndexMigration(), new PunishmentTemplateMigration(),
                new MuteKindMigration()).forEach(migrations::register);
        migrations.runPending();
        punishments = new PunishmentService(new JdbcPunishmentRepository(dataSource, new ImmediateScheduler()));
        ActionExecutor executor = new ActionExecutor(new ActionRegistry(), mock(AuditService.class), Logger.getAnonymousLogger());
        executor.addGuard(new ActionGuard() {
            @Override
            public Optional<ValidationError> check(ActionContext context, ActionId action, ActionTarget target) {
                return Optional.empty();
            }

            @Override
            public Optional<ValidationError> checkUndo(ActionContext context, ActionId action, ActionTarget issuer) {
                return owner.equals(issuer.playerId())
                        ? Optional.of(ValidationError.of(ActionResult.FailureReason.NOT_PERMITTED, TOO_HIGH, issuer.displayName()))
                        : Optional.empty();
            }
        });
        lifting = new Lifting(punishments, executor);
    }

    @AfterEach
    void tearDown() throws Exception {
        ((AutoCloseable) dataSource).close();
    }

    private long issue(PunishmentType type, UUID by, MuteKind kind) {
        Instant end = type.name().startsWith("TEMP") ? Instant.now().plusSeconds(3600) : null;
        return punishments.issue(type, steve, "Steve", null, by, "Admin", "x", end, null, kind).join().id();
    }

    private long issue(PunishmentType type) {
        return issue(type, null, MuteKind.FULL);
    }

    private <I> ActionResult<List<Punishment>> run(Action<I, List<Punishment>> action, I input) {
        return action.execute(moderator, input).join();
    }

    private void assertLifted(ActionResult<List<Punishment>> result, String key, long number, Object... args) {
        ActionResult.Success<List<Punishment>> lifted = assertInstanceOf(ActionResult.Success.class, result);
        assertEquals(List.of(number), lifted.value().stream().map(Punishment::id).toList());
        assertEquals(MessageKey.of(key), lifted.messageKey());
        assertEquals(List.of(args), lifted.messageArgs());
    }

    private static Object link(long... numbers) {
        return MessageService.markup(String.join(", ", LongStream.of(numbers).mapToObj(number ->
                "<click:run_command:'/admin punishment " + number + "'><white>#" + number + "</white></click>").toList()));
    }

    private boolean inForce(long number) {
        return punishments.findById(number).join().orElseThrow().active();
    }

    /** An hour for spam is lifted on appeal; the ban for cheating has nothing to do with it. */
    @Test
    void theOtherBanStays() {
        long spam = issue(PunishmentType.TEMP_BAN);
        long cheating = issue(PunishmentType.BAN);

        assertLifted(run(new UnbanAction(lifting), new UnbanInput(steve, spam)), "moderation.result.unban-others", spam,
                "Steve", Long.toString(spam), link(cheating));
        assertTrue(inForce(cheating));
        assertFalse(inForce(spam));

        assertLifted(run(new UnbanAction(lifting), new UnbanInput(steve, cheating)), "moderation.result.unban", cheating, "Steve", "1");
    }

    @Test
    void aMuteForOneChatAndOneForTheOther() {
        long chat = issue(PunishmentType.MUTE, null, MuteKind.CHAT);
        long voice = issue(PunishmentType.TEMP_MUTE, null, MuteKind.VOICE);
        long full = issue(PunishmentType.MUTE);
        issue(PunishmentType.BAN);

        ActionResult.Success<List<Punishment>> lifted = assertInstanceOf(ActionResult.Success.class,
                run(new UnmuteAction(lifting), new UnmuteInput(steve, full)));
        assertTrue(ModerationResults.othersInForce(lifted));
        assertLifted(run(new UnmuteAction(lifting), new UnmuteInput(steve, voice)), "moderation.result.unmute-others", voice,
                "Steve", Long.toString(voice), link(chat));
        assertTrue(inForce(chat));
        assertLifted(run(new UnmuteAction(lifting), new UnmuteInput(steve, chat)), "moderation.result.unmute", chat, "Steve", "1");
    }

    @Test
    void whoIsFrozenTwiceStaysFrozenOnce() {
        long first = issue(PunishmentType.FREEZE);
        long second = issue(PunishmentType.FREEZE);
        frozen.setFrozen(steve, true);
        UnfreezeAction unfreeze = new UnfreezeAction(frozen, lifting);

        assertLifted(run(unfreeze, new UnfreezeInput(steve, first)), "moderation.result.unfreeze-others", first,
                "Steve", Long.toString(first), link(second));
        assertTrue(frozen.isFrozen(steve));

        assertLifted(run(unfreeze, new UnfreezeInput(steve, second)), "moderation.result.unfreeze", second, "Steve", "1");
        assertFalse(frozen.isFrozen(steve));
    }

    /** With /unban the owner's ban is in the way, by its number a colleague's is not. */
    @Test
    void aRankIsOnlyAskedAboutThisOne() {
        long colleagues = issue(PunishmentType.TEMP_BAN, UUID.randomUUID(), MuteKind.FULL);
        long owners = issue(PunishmentType.BAN, owner, MuteKind.FULL);
        UnbanAction unban = new UnbanAction(lifting);

        for (UnbanInput refused : List.of(new UnbanInput(steve), new UnbanInput(steve, owners))) {
            assertEquals(TOO_HIGH, assertInstanceOf(ActionResult.Failure.class, run(unban, refused)).messageKey());
        }
        assertInstanceOf(ActionResult.Success.class, run(unban, new UnbanInput(steve, colleagues)));
        assertTrue(inForce(owners));
    }

    @Test
    void withoutANumberEverythingEndsAsBefore() {
        issue(PunishmentType.TEMP_BAN);
        issue(PunishmentType.IP_BAN);
        long mute = issue(PunishmentType.MUTE);

        ActionResult.Success<List<Punishment>> lifted =
                assertInstanceOf(ActionResult.Success.class, run(new UnbanAction(lifting), new UnbanInput(steve)));

        assertEquals(MessageKey.of("moderation.result.unban"), lifted.messageKey());
        assertEquals(List.of("Steve", "2"), lifted.messageArgs());
        assertTrue(inForce(mute));
        assertEquals(MessageKey.of("moderation.action.not-banned"),
                assertInstanceOf(ActionResult.Failure.class, run(new UnbanAction(lifting), new UnbanInput(steve))).messageKey());
    }

    /** The number of a mute, of somebody else's ban, of one that is over: an unban by number ends nothing. */
    @Test
    void aNumberThatIsNoBanInForceOfThisPlayerLiftsNothing() {
        long mute = issue(PunishmentType.MUTE);
        long ban = issue(PunishmentType.BAN);
        long over = punishments.issue(PunishmentType.TEMP_BAN, steve, "Steve", null, null, "Admin", "x", Instant.now().minusSeconds(1)).join().id();
        UnbanAction unban = new UnbanAction(lifting);

        for (UnbanInput wrong : List.of(new UnbanInput(steve, mute), new UnbanInput(UUID.randomUUID(), ban), new UnbanInput(steve, over),
                new UnbanInput(steve, 99))) {
            ActionResult.Failure<?> failure = assertInstanceOf(ActionResult.Failure.class, run(unban, wrong));
            assertEquals(MessageKey.of("moderation.punishment.nothing-to-lift"), failure.messageKey());
            assertEquals(List.of(Long.toString(wrong.number())), failure.messageArgs());
        }
        assertTrue(inForce(mute));
        assertTrue(inForce(ban));
    }

    /** Banned here and imported from the vanilla list: the address stays banned, although the second one is not Steve's. */
    @Test
    void anotherBanOnTheSameAddressIsNamedToo() {
        long steves = punishments.issue(PunishmentType.IP_BAN, steve, "Steve", "203.0.113.77", null, "Admin", "x", null).join().id();
        long imported = punishments.issue(PunishmentType.IP_BAN, UUID.randomUUID(), "203.0.113.77", "203.0.113.77", null, "Admin", "x", null)
                .join().id();

        assertLifted(run(new UnbanAction(lifting), new UnbanInput(steve, steves)), "moderation.result.unban-others", steves,
                "Steve", Long.toString(steves), link(imported));
    }

    @Test
    void aLongListEndsSomewhere() {
        long first = issue(PunishmentType.BAN);
        for (int i = 0; i < 6; i++) {
            issue(PunishmentType.BAN);
        }

        ActionResult.Success<List<Punishment>> lifted =
                assertInstanceOf(ActionResult.Success.class, run(new UnbanAction(lifting), new UnbanInput(steve, first)));

        String others = lifted.messageArgs().getLast().toString();
        assertEquals(5, others.split("run_command").length - 1);
        assertTrue(others.endsWith(", ..."), others);
    }
}
