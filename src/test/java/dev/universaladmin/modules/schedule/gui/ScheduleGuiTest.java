package dev.universaladmin.modules.schedule.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.schedule.Kinds;
import dev.universaladmin.modules.schedule.SchedulePermissions;
import dev.universaladmin.modules.schedule.SchedulePlan;
import dev.universaladmin.modules.schedule.ScheduleService;
import dev.universaladmin.modules.schedule.ScheduleTexts;
import dev.universaladmin.modules.schedule.ScheduledTask;
import dev.universaladmin.modules.schedule.TaskRules;
import dev.universaladmin.modules.schedule.TaskState;
import dev.universaladmin.modules.schedule.TaskView;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskKindRegistry;
import dev.universaladmin.schedule.TaskOptions;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A button that cannot work says why (ADR 0037) - what the page of a task tells about each state. */
class ScheduleGuiTest {

    private static final Instant NOW = Instant.parse("2026-06-10T12:00:00Z");
    private static final Instant TONIGHT = Instant.parse("2026-06-10T20:00:00Z");
    private static final String RESTART = "universaladmin.server.restart";

    private final NetworkService network = mock(NetworkService.class);
    private final ScheduleService schedule = mock(ScheduleService.class);
    private final TaskRules rules = mock(TaskRules.class);
    private final Player viewer = mock(Player.class);
    private final TaskKind kind = mock(TaskKind.class);
    private ScheduleGui gui;

    @BeforeEach
    void setUp() {
        MessageService messages = RealMessages.load("en_US");
        ScheduleTexts texts = new ScheduleTexts(messages, new Kinds(new TaskKindRegistry(), Logger.getLogger("test")), () -> "en_US");
        gui = new ScheduleGui(null, messages, schedule, rules, texts, null, network, null, null);
        when(network.serverNameKnown()).thenReturn(true);
        when(schedule.now()).thenReturn(NOW);
        when(schedule.zone()).thenReturn(ZoneOffset.UTC);
        when(rules.checkServer(any(), any())).thenReturn(Optional.empty());
        when(rules.checkUse(any(), any(), any(), any())).thenReturn(Optional.empty());
        when(viewer.hasPermission(anyString())).thenReturn(false);
        when(viewer.hasPermission(eq(SchedulePermissions.MANAGE.value()))).thenReturn(true);
    }

    @Test
    void whatIsPlannedCanBeStartedSkippedAndMoved() {
        TaskView planned = view(true, kind, true, TONIGHT, null, false);
        assertEquals(Optional.empty(), gui.whyNotStart(planned));
        assertEquals(Optional.empty(), gui.whyNoNextRun(planned));
        assertEquals(List.of("Next: in 8 h (today at 20:00)"), plain(gui.state(planned)));
    }

    @Test
    void whileItCountsDownItCanBeStoppedButNotStartedAgain() {
        TaskView countdown = view(true, kind, true, null, NOW.plusSeconds(30), false);
        assertEquals("Countdown running: 30 s left", plain(gui.whyNotStart(countdown)));
        assertEquals(Optional.empty(), gui.whyNoNextRun(countdown));
    }

    @Test
    void oneThatIsSwitchedOffCanBeStartedByHandAndHasNoNextRun() {
        TaskView off = view(false, kind, true, null, null, false);
        assertEquals(Optional.empty(), gui.whyNotStart(off));
        assertEquals("Switched off", plain(gui.whyNoNextRun(off)));
    }

    @Test
    void theOthersSayWhatIsInTheWay() {
        TaskView over = view(true, kind, true, null, null, false);
        assertEquals("Done - will not run again", plain(gui.whyNoNextRun(over)));
        TaskView running = view(true, kind, true, null, null, true);
        assertEquals("Running right now", plain(gui.whyNotStart(running)));
        assertEquals("Running right now", plain(gui.whyNoNextRun(running)));
        TaskView elsewhere = view(true, kind, false, null, null, false);
        assertEquals("Runs on the server lobby", plain(gui.whyNotStart(elsewhere)));
        assertEquals("Runs on the server lobby", plain(gui.whyNoNextRun(elsewhere)));
        TaskView gone = view(true, null, true, null, null, false);
        assertEquals("Does not run: backup:world is not available here", plain(gui.whyNotStart(gone)));
        assertEquals("Does not run: backup:world is not available here", plain(gui.whyNoNextRun(gone)));
    }

    /** Without a name of its own this server does not know that the task may be meant for it. */
    @Test
    void aServerWithoutANameSaysSo() {
        when(network.serverNameKnown()).thenReturn(false);
        List<String> lines = plain(gui.state(view(true, kind, false, null, null, false)));
        assertEquals(2, lines.size(), lines::toString);
        assertTrue(lines.get(1).contains("network.server-name"), lines::toString);
        assertEquals(List.of("Switched off"), plain(gui.state(view(false, kind, false, null, null, false))));
    }

    /** Who may not restart the server can stop the nightly restart, but not bring it back: no "undo" that would be refused. */
    @Test
    void switchingOffTakesLessThanSwitchingOn() {
        ScheduledTask on = view(true, kind, true, TONIGHT, null, false).task();
        ScheduledTask off = view(false, kind, true, null, null, false).task();
        assertTrue(gui.mayToggle(viewer, on));
        assertTrue(gui.mayToggle(viewer, off));

        when(rules.checkUse(any(), any(), any(), any())).thenReturn(Optional.of(
                ValidationError.of(FailureReason.NOT_PERMITTED, MessageKey.of("schedule.error.not-allowed"), RESTART)));
        assertTrue(gui.mayToggle(viewer, on));
        assertFalse(gui.mayToggle(viewer, off));

        when(viewer.hasPermission(eq(SchedulePermissions.MANAGE.value()))).thenReturn(false);
        assertFalse(gui.mayToggle(viewer, on));
    }

    private TaskView view(boolean enabled, TaskKind does, boolean here, Instant next, Instant dueAt, boolean running) {
        ScheduledTask task = new ScheduledTask(1, "Night", "lobby", enabled, new SchedulePlan.Every(60), Key.of("backup", "world"),
                TaskOptions.NONE, "Admin", Instant.EPOCH, Instant.EPOCH);
        return new TaskView(task, does, TaskState.fresh(1, "lobby"), here, next, false, dueAt, running, Duration.ZERO);
    }

    private static String plain(Optional<Component> line) {
        return line.map(PlainTextComponentSerializer.plainText()::serialize).orElse("");
    }

    private static List<String> plain(List<Component> lines) {
        return lines.stream().map(PlainTextComponentSerializer.plainText()::serialize).toList();
    }
}
