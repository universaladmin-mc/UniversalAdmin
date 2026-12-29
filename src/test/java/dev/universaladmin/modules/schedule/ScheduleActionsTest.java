package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.schedule.action.ScheduleActions;
import dev.universaladmin.modules.schedule.action.ScheduleActions.EditInput;
import dev.universaladmin.modules.schedule.action.ScheduleActions.PostponeInput;
import dev.universaladmin.modules.schedule.action.ScheduleActions.TaskInput;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.schedule.TaskOptions;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What staff may do with a planned run, and what they are told. */
class ScheduleActionsTest extends ScheduleBench {

    private static final PermissionNode RESTART_SERVER = PermissionNode.of("test.restart");

    private Server server;
    private TaskRules rules;
    private ScheduleTexts texts;

    @BeforeEach
    void setUp() {
        clock.set("2026-06-10T12:00");
        server = new Server("local");
        server.operations.kinds.register(new Kind("guarded", server.operations) {
            @Override
            public List<PermissionNode> permissions(TaskOptions options) {
                return List.of(RESTART_SERVER);
            }
        });
        texts = new ScheduleTexts(RealMessages.load("en_US"), server.kinds, () -> "en_US");
        rules = new TaskRules(server.kinds, texts, server.network);
    }

    private static ActionContext staff(PermissionNode... permissions) {
        Actor actor = mock(Actor.class);
        when(actor.displayName()).thenReturn("Mod");
        when(actor.hasPermission(any())).thenAnswer(call -> Set.of(permissions).contains(call.<PermissionNode>getArgument(0)));
        return new ActionContext(actor, Source.GUI);
    }

    /** @param reason why it did not work, or {@code null} */
    private record Answer(FailureReason reason, String text, List<Object> args) {
    }

    private static <I, R> Answer run(Action<I, R> action, ActionContext context, I input) {
        return switch (action.execute(context, input).join()) {
            case ActionResult.Success<R> success -> new Answer(null, success.messageKey().value(), success.messageArgs());
            case ActionResult.Failure<R> failure -> new Answer(failure.reason(), failure.messageKey().value(), failure.messageArgs());
        };
    }

    /** Postponing the restart of 04:00 to 20:00 is planning a restart at 20:00. Leaving one out is not. */
    @Test
    void postponingTakesTheRightToWhatTheTaskDoesSkippingDoesNot() {
        long id = server.create("Restart", daily("20:00"), new What("guarded", 0));
        ScheduleActions.Postpone postpone = new ScheduleActions.Postpone(server.service, rules, texts, INLINE);
        PostponeInput hour = new PostponeInput(id, "Restart", Duration.ofHours(1));

        Answer refused = run(postpone, staff(SchedulePermissions.MANAGE), hour);
        assertEquals(FailureReason.NOT_PERMITTED, refused.reason());
        assertEquals(berlin("2026-06-10T20:00"), server.only().next());

        assertEquals("schedule.done.postponed", run(postpone, staff(RESTART_SERVER), hour).text());
        assertEquals(berlin("2026-06-10T21:00"), server.only().next());

        Answer skipped = run(new ScheduleActions.Skip(server.service, rules, texts, INLINE), staff(SchedulePermissions.MANAGE),
                new TaskInput(id, "Restart"));
        assertEquals("schedule.done.skipped", skipped.text());
        assertEquals(List.of("Restart", "today at 21:00", "tomorrow at 20:00"), skipped.args());
    }

    @Test
    void theLastRunThatIsSkippedHasNoNextOne() {
        long id = server.create("Event", new SchedulePlan.Once(LocalDateTime.parse("2026-06-10T20:00")), MESSAGE);

        assertEquals("schedule.done.skipped-last", run(new ScheduleActions.Skip(server.service, rules, texts, INLINE), staff(),
                new TaskInput(id, "Event")).text());
        assertEquals("schedule.error.nothing-planned", run(new ScheduleActions.Skip(server.service, rules, texts, INLINE), staff(),
                new TaskInput(id, "Event")).text());
    }

    @Test
    void skippingTooFarAheadIsRefusedWithTheReason() {
        long id = server.create("Tips", daily("20:00"), MESSAGE);
        ScheduleActions.Skip skip = new ScheduleActions.Skip(server.service, rules, texts, INLINE);
        Answer last = null;
        for (int i = 0; i <= ScheduleService.DAYS_AHEAD; i++) {
            last = run(skip, staff(), new TaskInput(id, "Tips"));
        }

        assertEquals("schedule.error.too-far-ahead", last.text());
        assertEquals(List.of("Tips", "60"), last.args());
    }

    /** Up at 19:58, "restart at 20:02" at 19:58:30: that is how people try it out, and it would never happen. */
    @Test
    void aRestartRightAfterTheStartIsRefusedWithTheFirstPossibleTime() {
        clock.set("2026-06-10T19:58:10");
        Server fresh = new Server("local");
        clock.set("2026-06-10T19:58:30");
        TaskRules own = new TaskRules(fresh.kinds, texts, fresh.network);
        ScheduleActions.Create create = new ScheduleActions.Create(fresh.service, own, texts, INLINE);

        Answer refused = run(create, staff(), RESTART.draft("Try", null, once("20:03")));
        assertEquals("schedule.error.just-started", refused.text());
        assertEquals(List.of("20:04"), refused.args());
        assertEquals("schedule.done.created", run(create, staff(), RESTART_AT_ONCE.draft("Later", null, once("20:04"))).text());
        assertEquals("schedule.done.created", run(create, staff(), MESSAGE.draft("Harmless", null, once("20:00"))).text());

        // Every day at 20:02 is a fine plan - but tonight is not meant.
        Answer daily = run(create, staff(), RESTART_AT_ONCE.draft("Daily", null, daily("20:02")));
        assertEquals("schedule.done.created-later", daily.text());
        assertEquals("tomorrow at 20:02", daily.args().get(2));
        assertEquals("schedule.done.created", run(create, staff(), RESTART_AT_ONCE.draft("Night", null, daily("04:00"))).text());

        fresh.pass(Duration.ofMinutes(10));
        assertEquals(List.of("Harmless", "Later"), fresh.operations.starts.stream().map(Start::task).toList());
    }

    @Test
    void whatWasSwitchedOffIsNotSwitchedOnForARunThatIsLeftOut() {
        long id = server.create("Tonight", once("20:02"), RESTART_AT_ONCE);
        server.service.setEnabled(id, false).join();
        clock.set("2026-06-10T19:58");
        Server fresh = new Server("local");
        ScheduleActions.Toggle on = new ScheduleActions.Toggle(true, fresh.service, new TaskRules(fresh.kinds, texts, fresh.network), INLINE);

        assertEquals("schedule.error.just-started", run(on, staff(), new TaskInput(id, "Tonight")).text());
    }

    private static SchedulePlan once(String time) {
        return new SchedulePlan.Once(LocalDateTime.parse("2026-06-10T" + time));
    }

    @Test
    void aTaskThatWasDeletedElsewhereNoLongerExists() {
        long id = server.create("Tips", daily("20:00"), MESSAGE);
        repository.tasks.clear();

        Answer edited = run(new ScheduleActions.Edit(server.service, rules, texts, INLINE), staff(),
                new EditInput(id, MESSAGE.draft("Tips", null, daily("21:00"))));

        assertEquals(FailureReason.NOT_FOUND, edited.reason());
        assertEquals("schedule.error.gone", edited.text());
        assertEquals("schedule.error.unknown", run(new ScheduleActions.Toggle(false, server.service, rules, INLINE), staff(),
                new TaskInput(id, "Tips")).text());
    }
}
