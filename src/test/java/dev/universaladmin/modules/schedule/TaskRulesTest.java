package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskKindRegistry;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Who may plan what - with console commands, the kind that needs the rules most. */
class TaskRulesTest {

    private static final Key COMMANDS = Key.core("commands");
    private static final TaskOptions SAVE = TaskOptions.NONE.with("commands", "/save-all\nsay saved");
    private static final Instant NOW = Instant.parse("2026-06-10T12:00:00Z");
    private static final ZoneId UTC = ZoneOffset.UTC;
    private static final Logger LOGGER = Logger.getLogger("test");

    private final MessageService messages = RealMessages.load("en_US");
    private final SettingsService settings = mock(SettingsService.class);
    private final TaskKindRegistry registry = new TaskKindRegistry();
    private final Kinds kinds = new Kinds(registry, LOGGER);
    private final TaskRules rules = new TaskRules(kinds, new ScheduleTexts(messages, kinds, () -> "en_US"), mock(NetworkService.class), false);
    private final TaskKind commands = new CommandsTask(messages, settings, LOGGER);

    @BeforeEach
    void setUp() {
        when(settings.get(ScheduleSettings.CONSOLE_COMMANDS)).thenReturn(true);
        registry.register(commands);
    }

    @Test
    void theRightToManageTheScheduleIsNoRightToTheConsole() {
        assertTrue(rules.checkUse(COMMANDS, SAVE, null, node -> true).isEmpty());

        ValidationError refusal = rules.checkUse(COMMANDS, SAVE, null, SchedulePermissions.MANAGE::equals).orElseThrow();
        assertEquals(FailureReason.NOT_PERMITTED, refusal.reason());
        assertEquals(List.of(SchedulePermissions.COMMANDS.value()), refusal.messageArgs());
        assertFalse(rules.mayUse(commands, SchedulePermissions.MANAGE::equals));
    }

    @Test
    void switchedOffInTheConfigurationNobodyMayUseThem() {
        when(settings.get(ScheduleSettings.CONSOLE_COMMANDS)).thenReturn(false);

        assertEquals("schedule.commands.off", rules.checkUse(COMMANDS, SAVE, null, node -> true).orElseThrow().messageKey().value());
    }

    @Test
    void aKindThatIsGoneCannotBeUsed() {
        registry.unregister(COMMANDS);

        assertEquals("schedule.error.kind-unknown", rules.checkUse(COMMANDS, SAVE, null, node -> true).orElseThrow().messageKey().value());
        assertEquals(Optional.empty(), rules.kind(COMMANDS));
    }

    @Test
    void theNameAndTheOptionsAreChecked() {
        assertTrue(rules.checkTask("Save", commands, SAVE).isEmpty());
        assertEquals("schedule.error.name-missing", rules.checkTask(" - ", commands, SAVE).orElseThrow().messageKey().value());
        assertEquals("schedule.error.name-too-long", rules.checkTask("x".repeat(49), commands, SAVE).orElseThrow().messageKey().value());
        assertEquals("schedule.commands.missing", rules.checkTask("Save", commands, TaskOptions.NONE.with("commands", " /\n"))
                .orElseThrow().messageKey().value());
    }

    @Test
    void aPlanHasToSuitTheKind() {
        TaskKind restart = mock(TaskKind.class);
        when(restart.shortestInterval()).thenReturn(Duration.ofHours(1));
        when(restart.lead(TaskOptions.NONE)).thenReturn(Duration.ofMinutes(15));

        assertEquals(Optional.empty(), plan(new SchedulePlan.Every(60), restart));
        ValidationError tooOften = plan(new SchedulePlan.Every(30), restart).orElseThrow();
        assertEquals("schedule.error.too-often", tooOften.messageKey().value());
        assertEquals(List.of("1 h"), tooOften.messageArgs());

        when(restart.lead(TaskOptions.NONE)).thenReturn(Duration.ofHours(1));
        assertEquals("schedule.error.warning-too-long", plan(new SchedulePlan.Daily(List.of(LocalTime.of(4, 0), LocalTime.of(5, 0))), restart)
                .orElseThrow().messageKey().value());
        assertEquals("schedule.error.time-past", plan(new SchedulePlan.Once(LocalDateTime.parse("2026-06-10T11:00")), restart)
                .orElseThrow().messageKey().value());
    }

    /** Every 61 minutes is not too often - but 23:23 and 00:00 are. */
    @Test
    void anIntervalThatLeavesAShortGapBeforeMidnightSaysSo() {
        TaskKind restart = mock(TaskKind.class);
        when(restart.shortestInterval()).thenReturn(Duration.ofHours(1));
        when(restart.lead(TaskOptions.NONE)).thenReturn(Duration.ofMinutes(15));

        ValidationError uneven = plan(new SchedulePlan.Every(61), restart).orElseThrow();
        assertEquals("schedule.error.uneven-interval", uneven.messageKey().value());
        assertEquals(List.of("37 min"), uneven.messageArgs());
        assertEquals("schedule.error.too-often", plan(new SchedulePlan.Every(31), restart).orElseThrow().messageKey().value());
        assertEquals(Optional.empty(), plan(new SchedulePlan.Every(300), restart), "20:00 and 00:00 are far enough apart");

        when(restart.shortestInterval()).thenReturn(Duration.ZERO);
        when(restart.lead(TaskOptions.NONE)).thenReturn(Duration.ofMinutes(45));
        assertEquals("schedule.error.uneven-interval", plan(new SchedulePlan.Every(70), restart).orElseThrow().messageKey().value(),
                "the warnings would begin before the previous run");
    }

    /** A kind that cannot say what it takes: not even somebody with every permission may use it. */
    @Test
    void permissionsNobodyKnowsAreRefused() {
        TaskKind odd = mock(TaskKind.class);
        when(odd.permissions(any())).thenReturn(null);

        assertEquals("schedule.kind-broken", rules.checkPermissions(odd, TaskOptions.NONE, null, node -> true).orElseThrow().messageKey().value());
        assertFalse(rules.mayUse(odd, node -> true));
    }

    @Test
    void twoKindsCannotShareAnId() {
        assertThrows(IllegalStateException.class, () -> registry.register(new CommandsTask(messages, settings, LOGGER)));
        assertEquals(List.of(COMMANDS), rules.kinds().stream().map(TaskKind::id).toList());
    }

    private Optional<ValidationError> plan(SchedulePlan plan, TaskKind kind) {
        return rules.checkPlan(plan, kind, TaskOptions.NONE, NOW, UTC);
    }
}
