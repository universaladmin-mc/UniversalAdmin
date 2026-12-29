package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.localization.ResultMessages;
import dev.universaladmin.modules.schedule.action.ScheduleActions;
import dev.universaladmin.modules.schedule.action.ScheduleActions.EditInput;
import dev.universaladmin.modules.schedule.action.ScheduleActions.PostponeInput;
import dev.universaladmin.modules.schedule.action.ScheduleActions.RunInput;
import dev.universaladmin.modules.schedule.action.ScheduleActions.SkipInput;
import dev.universaladmin.modules.schedule.action.ScheduleActions.TaskInput;
import dev.universaladmin.permission.PermissionDefault;
import dev.universaladmin.permission.PermissionDefinition;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.schedule.TaskOptions;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A network has one schedule, but permissions per server: what somebody of the build server may do to the others. */
class OtherServersTest extends ScheduleBench {

    private static final PermissionNode RESTART_SERVER = PermissionNode.of("test.restart");
    private static final PermissionNode EVERYWHERE = PermissionNode.of("test.restart.everywhere");
    private static final Key GUARDED = Key.of("test", "guarded");
    private static final What STOP = new What("guarded", 0);

    private Server build;
    private Server survival;
    private TaskRules rules;
    private ScheduleTexts texts;

    @BeforeEach
    void setUp() {
        clock.set("2026-06-10T12:00");
        build = new Server("build", true);
        survival = new Server("survival", true);
        for (Server server : List.of(build, survival)) {
            register(server);
        }
        texts = new ScheduleTexts(RealMessages.load("en_US"), build.kinds, () -> "en_US");
        rules = new TaskRules(build.kinds, texts, build.network, false);
    }

    private void register(Server server) {
        server.operations.kinds.register(new Kind("guarded", server.operations) {
            @Override
            public List<PermissionNode> permissions(TaskOptions options) {
                return List.of(RESTART_SERVER);
            }

            @Override
            public List<PermissionNode> permissionsEverywhere(TaskOptions options) {
                return List.of(EVERYWHERE);
            }
        });
    }

    private static ActionContext builder(PermissionNode... more) {
        Set<PermissionNode> permissions = new HashSet<>(Set.of(more));
        permissions.add(SchedulePermissions.MANAGE);
        permissions.add(RESTART_SERVER);
        Actor actor = mock(Actor.class);
        when(actor.displayName()).thenReturn("Builder");
        when(actor.hasPermission(any())).thenAnswer(call -> permissions.contains(call.<PermissionNode>getArgument(0)));
        return new ActionContext(actor, Source.GUI);
    }

    private static <I, R> void refused(PermissionNode missing, Action<I, R> action, ActionContext context, I input) {
        ActionResult.Failure<R> failure = (ActionResult.Failure<R>) action.execute(context, input).join();
        assertEquals(ActionResult.FailureReason.NOT_PERMITTED, failure.reason());
        assertEquals(List.of(missing.value()), failure.messageArgs());
    }

    private static <I, R> void works(Action<I, R> action, ActionContext context, I input) {
        ActionResult<R> result = action.execute(context, input).join();
        assertTrue(result instanceof ActionResult.Success, result::toString);
    }

    @Test
    void rightsOnOneServerDoNotReachTheOthers() {
        ScheduleActions.Create create = new ScheduleActions.Create(build.service, rules, texts, INLINE);

        refused(SchedulePermissions.NETWORK, create, builder(), STOP.draft("Stop survival", "survival", daily("12:30")));
        refused(SchedulePermissions.NETWORK, create, builder(), STOP.draft("Stop all", null, daily("12:30")));
        works(create, builder(), STOP.draft("Stop build", "Build", daily("12:30")));
        works(create, builder(SchedulePermissions.NETWORK), STOP.draft("Stop survival", "survival", daily("12:30")));

        survival.service.reload().join();
        survival.pass(Duration.ofHours(1));
        assertEquals(1, survival.operations.count("Stop survival"));
    }

    /** Like the maintenance of the whole network, which has a permission of its own. */
    @Test
    void everyServerTakesWhatTheActionTakesForAllOfThem() {
        ScheduleActions.Create create = new ScheduleActions.Create(build.service, rules, texts, INLINE);

        refused(EVERYWHERE, create, builder(SchedulePermissions.NETWORK), STOP.draft("Stop all", null, daily("12:30")));
        works(create, builder(SchedulePermissions.NETWORK, EVERYWHERE), STOP.draft("Stop all", null, daily("12:30")));
    }

    @Test
    void nothingCanBeDoneToATaskOfOtherServersEither() {
        long all = build.service.create(STOP.draft("Stop all", null, daily("12:30")), "Admin").join().id();
        long theirs = build.service.create(STOP.draft("Stop survival", "survival", daily("12:30")), "Admin").join().id();
        long own = build.service.create(STOP.draft("Stop build", "build", daily("12:30")), "Admin").join().id();
        ScheduleActions.Edit edit = new ScheduleActions.Edit(build.service, rules, texts, INLINE);

        for (long id : new long[] {all, theirs}) {
            TaskInput task = TaskInput.of(build.service.task(id).orElseThrow().task());
            for (Action<TaskInput, ?> action : List.<Action<TaskInput, ?>>of(
                    new ScheduleActions.Toggle(true, build.service, rules, INLINE),
                    new ScheduleActions.Toggle(false, build.service, rules, INLINE),
                    new ScheduleActions.Delete(build.service, rules, INLINE))) {
                refused(SchedulePermissions.NETWORK, action, builder(), task);
            }
            refused(SchedulePermissions.NETWORK, new ScheduleActions.Postpone(build.service, rules, texts, INLINE), builder(),
                    new PostponeInput(id, task.name(), Duration.ofHours(1), null));
            refused(SchedulePermissions.NETWORK, new ScheduleActions.Skip(build.service, rules, texts, INLINE), builder(),
                    new SkipInput(id, task.name(), null));
            // Neither taking it over nor handing one's own to somebody else.
            refused(SchedulePermissions.NETWORK, edit, builder(), new EditInput(id, STOP.draft(task.name(), "build", daily("12:30"))));
        }
        refused(SchedulePermissions.NETWORK, edit, builder(), new EditInput(own, STOP.draft("Stop build", "survival", daily("12:30"))));
        refused(SchedulePermissions.NETWORK, edit, builder(), new EditInput(own, STOP.draft("Stop build", null, daily("12:30"))));
        refused(SchedulePermissions.NETWORK, new ScheduleActions.Run(build.service, rules, INLINE), builder(),
                RunInput.byHand(build.service.task(all).orElseThrow().task()));

        works(edit, builder(), new EditInput(own, STOP.draft("Stop build", "build", daily("13:30"))));
        works(new ScheduleActions.Toggle(false, build.service, rules, INLINE), builder(), new TaskInput(own, "Stop build"));
        works(new ScheduleActions.Delete(build.service, rules, INLINE), builder(), new TaskInput(own, "Stop build"));
        works(new ScheduleActions.Toggle(false, build.service, rules, INLINE), builder(SchedulePermissions.NETWORK), new TaskInput(all, "Stop all"));
    }

    /** Without a network, "every server" is the only one there is. */
    @Test
    void aServerOfItsOwnNeedsNoSuchRight() {
        Server alone = new Server("local");
        register(alone);
        TaskRules own = new TaskRules(alone.kinds, texts, alone.network, false);

        works(new ScheduleActions.Create(alone.service, own, texts, INLINE), builder(), STOP.draft("Stop", null, daily("12:30")));
        assertTrue(own.checkUse(GUARDED, TaskOptions.NONE, "somewhere-else", RESTART_SERVER::equals).isEmpty());
    }

    /** One MySQL database, network mode off: the servers cannot tell their tasks apart, so staff have to know. */
    @Test
    void serversThatOnlyShareTheDatabaseAllRunItAndStaffReadThat() {
        Server lobby = new Server("lobby");
        Server creative = new Server("creative");
        List.of(lobby, creative).forEach(this::register);
        TaskRules shared = new TaskRules(lobby.kinds, texts, lobby.network, true);
        ScheduleActions.Create create = new ScheduleActions.Create(lobby.service, shared, texts, INLINE);

        String answer = answer(create, STOP.draft("Stop", null, daily("12:30")));
        assertTrue(answer.endsWith(". Every server on this database runs this task. For one server only, switch on network mode."), answer);
        creative.service.reload().join();
        for (int second = 0; second < 3600; second++) {
            clock.advance(Duration.ofSeconds(1));
            lobby.service.tick();
            creative.service.tick();
        }
        assertEquals(1, lobby.operations.count("Stop"));
        assertEquals(1, creative.operations.count("Stop"));

        ScheduleActions.Edit edit = new ScheduleActions.Edit(lobby.service, shared, texts, INLINE);
        long id = lobby.task("Stop").task().id();
        assertTrue(answer(edit, new EditInput(id, STOP.draft("Stop", null, daily("13:30")))).contains("Every server on this database"));
        assertFalse(answer(edit, new EditInput(id, STOP.draft("Stop", "lobby", daily("13:30")))).contains("database"), "a task of one server");

        TaskRules alone = new TaskRules(lobby.kinds, texts, lobby.network, false);
        assertEquals("Created Alone: every day at 12:30.",
                answer(new ScheduleActions.Create(lobby.service, alone, texts, INLINE), STOP.draft("Alone", null, daily("12:30"))));
        TaskRules inNetwork = new TaskRules(build.kinds, texts, build.network, true);
        assertEquals("Created Everywhere: every day at 12:30.",
                answer(new ScheduleActions.Create(build.service, inNetwork, texts, INLINE), STOP.draft("Everywhere", null, daily("12:30"))));
    }

    private static <I, R> String answer(Action<I, R> action, I input) {
        ActionResult<R> result = action.execute(builder(SchedulePermissions.NETWORK, EVERYWHERE), input).join();
        assertTrue(result instanceof ActionResult.Success, result::toString);
        return PlainTextComponentSerializer.plainText().serialize(ComponentMessages.render(
                ResultMessages.of(RealMessages.load("en_US"), result, null)));
    }

    /** An operator of the build server is one there only. */
    @Test
    void operatorsDoNotHaveItByDefault() {
        PermissionDefinition network = SchedulePermissions.all().stream()
                .filter(permission -> permission.node().equals(SchedulePermissions.NETWORK)).findFirst().orElseThrow();

        assertEquals("universaladmin.schedule.network", network.node().value());
        assertEquals(PermissionDefault.FALSE, network.defaultValue());
        assertFalse(rules.checkServer(null, node -> false).isEmpty());
    }
}
