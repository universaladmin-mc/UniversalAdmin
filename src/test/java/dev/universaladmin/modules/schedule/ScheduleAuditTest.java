package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.action.Source;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.module.ModuleContext;
import dev.universaladmin.modules.schedule.action.ScheduleActions;
import dev.universaladmin.modules.schedule.action.ScheduleActions.EditInput;
import dev.universaladmin.modules.schedule.action.ScheduleActions.TaskInput;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.settings.SettingsService;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Create "op Steve", run it, delete it: the audit log has to say what that was, not only that it was called "Tips". */
class ScheduleAuditTest extends ScheduleBench {

    private static final ActionContext CONSOLE = new ActionContext(Actor.console(), Source.COMMAND);

    private final Map<ActionId, ActionDefinition<?, ?>> actions = new HashMap<>();
    private Server server;

    @BeforeEach
    void setUp() {
        server = new Server("lobby", true);
        SettingsService settings = mock(SettingsService.class);
        when(settings.get(ScheduleSettings.CONSOLE_COMMANDS)).thenReturn(true);
        server.operations.kinds.register(new CommandsTask(RealMessages.load("en_US"), settings, LOGGER));
        UniversalAdmin platform = mock(UniversalAdmin.class);
        when(platform.network()).thenReturn(server.network);
        ModuleContext context = mock(ModuleContext.class);
        when(context.platform()).thenReturn(platform);
        doAnswer(call -> {
            ActionDefinition<?, ?> definition = call.getArgument(0);
            return actions.put(definition.id(), definition);
        }).when(context).registerAction(any());
        ScheduleTexts texts = new ScheduleTexts(RealMessages.load("en_US"), server.kinds, () -> "en_US");
        ScheduleModule.registerActions(context, server.service, server.kinds, new TaskRules(server.kinds, texts, server.network, false), texts, INLINE);
    }

    @SuppressWarnings("unchecked")
    private <I, R> AuditDetails recorded(ActionId id, I input) {
        ActionDefinition<I, R> definition = (ActionDefinition<I, R>) actions.get(id);
        // Whoever clicks reads German; the log has one language.
        ActionResult<R> result = LocaleScope.call("de_DE", () -> definition.action().execute(CONSOLE, input).join());
        assertTrue(result instanceof ActionResult.Success, result::toString);
        return LocaleScope.call("de_DE", () -> definition.auditDetails().apply(input, result));
    }

    @Test
    void whatWasPlannedIsRecordedWithEveryCommand() {
        TaskDraft tips = new TaskDraft("Tips", null, daily("04:00"), Key.core("commands"),
                TaskOptions.NONE.with("commands", "say hello\nop Steve"));
        String created = """
                Tips: Console commands, every day at 04:00
                Runs on: every server
                commands:
                say hello
                op Steve""";

        AuditDetails create = recorded(ScheduleActions.CREATE, tips);
        assertNull(create.oldValue());
        assertEquals(created, create.newValue());

        long id = server.only().task().id();
        AuditDetails edit = recorded(ScheduleActions.EDIT, new EditInput(id, new TaskDraft("Hello", "lobby", daily("05:00"),
                Key.core("commands"), TaskOptions.NONE.with("commands", "say hello"))));
        String edited = """
                Hello: Console commands, every day at 05:00
                Runs on: lobby
                commands: say hello""";
        assertEquals(created, edit.oldValue());
        assertEquals(edited, edit.newValue());

        AuditDetails delete = recorded(ScheduleActions.DELETE, new TaskInput(id, "Hello"));
        assertEquals(edited, delete.oldValue());
        assertNull(delete.newValue());
    }
}
