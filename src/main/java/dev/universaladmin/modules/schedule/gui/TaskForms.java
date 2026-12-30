package dev.universaladmin.modules.schedule.gui;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.schedule.ScheduleInput;
import dev.universaladmin.modules.schedule.SchedulePlan;
import dev.universaladmin.modules.schedule.ScheduledTask;
import dev.universaladmin.modules.schedule.TaskDraft;
import dev.universaladmin.modules.schedule.action.ScheduleActions;
import dev.universaladmin.network.NetworkServer;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.settings.CoreSettings;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Creating and editing a task, one question at a time: what should happen
 * (the form of the {@link TaskKind}), then when (the {@link PlanPage}, a form per
 * kind of plan). Whatever cannot be used brings the same form back with
 * everything that was typed and the reason on top - nothing has to be
 * entered twice.
 */
final class TaskForms {

    private static final String ALL = "*";
    private static final int NAME_LENGTH = ScheduledTask.MAX_NAME_LENGTH;
    /** The keys of the schedule's own inputs next to those of the kind. */
    private static final String NAME = "task_name";
    private static final String SERVER = "task_server";

    /** The kinds of plan there are to choose from. */
    enum PlanKind {
        EVERY, DAILY, WEEKLY, ONCE;

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        static PlanKind of(SchedulePlan plan) {
            return switch (plan) {
                case SchedulePlan.Every ignored -> EVERY;
                case SchedulePlan.Daily ignored -> DAILY;
                case SchedulePlan.Weekly ignored -> WEEKLY;
                case SchedulePlan.Once ignored -> ONCE;
            };
        }
    }

    private final ScheduleGui gui;
    private final Player viewer;
    /** The task being edited, or {@code 0} for a new one. */
    private final long taskId;
    /** What it was when the first form opened, or {@code null} for a new one. */
    private final TaskDraft shown;

    TaskForms(ScheduleGui gui, Player viewer) {
        this(gui, viewer, 0, null);
    }

    TaskForms(ScheduleGui gui, Player viewer, ScheduledTask task) {
        this(gui, viewer, task.id(), TaskDraft.of(task));
    }

    private TaskForms(ScheduleGui gui, Player viewer, long taskId, TaskDraft shown) {
        this.gui = gui;
        this.viewer = viewer;
        this.taskId = taskId;
        this.shown = shown;
    }

    // --- The way through ------------------------------------------------------------

    /** A new task of this kind, with usual values to start from. */
    void create(TaskKind kind) {
        create(new TaskDraft(gui.messages().get(kind.name()), gui.usualServer(viewer), null, kind.id(), kind.usual()));
    }

    /** A new task that is filled in already. */
    void create(TaskDraft draft) {
        askTask(draft, null, filled -> {
            if (filled.plan() == null) {
                new PlanPage(gui, this, filled).open(viewer);
            } else {
                askPlan(filled, PlanKind.of(filled.plan()));
            }
        });
    }

    void editTask() {
        askTask(shown, null, this::save);
    }

    void editPlan() {
        new PlanPage(gui, this, shown).open(viewer);
    }

    void askPlan(TaskDraft draft, PlanKind kind) {
        askPlan(draft, kind, GuiForm.Response.of(values(draft.plan(), kind)), null);
    }

    void cancel() {
        if (taskId == 0) {
            gui.openHome(viewer);
        } else {
            gui.openTask(viewer, taskId);
        }
    }

    private void save(TaskDraft draft) {
        if (taskId == 0) {
            gui.run(viewer, ScheduleActions.CREATE, draft, () -> gui.openHome(viewer));
        } else {
            gui.run(viewer, ScheduleActions.EDIT, new ScheduleActions.EditInput(taskId, shown, draft), () -> gui.openTask(viewer, taskId));
        }
    }

    // --- What should happen ------------------------------------------------------------

    /** @param draft what the form shows - after a mistake, what was typed */
    private void askTask(TaskDraft draft, Component error, Consumer<TaskDraft> then) {
        Optional<TaskKind> found = gui.rules().kind(draft.kind());
        if (found.isEmpty()) {
            viewer.sendMessage(text("schedule.error.kind-unknown", draft.kind().toString()));
            cancel();
            return;
        }
        TaskKind kind = found.get();
        GuiForm.Builder form = GuiForm.builder(text("schedule.form.title." + (taskId == 0 ? "new" : "edit"), gui.messages().get(kind.name())));
        if (error != null) {
            form.message(error);
        }
        form.text(NAME, text("schedule.form.name"), draft.name(), NAME_LENGTH);
        if (!answers(kind, () -> kind.form(form, draft.options()))) {
            return;
        }
        // Whoever may only plan for this server has nothing to choose from.
        boolean anyServer = gui.network().enabled() && gui.mayUseServer(viewer, null);
        if (anyServer) {
            form.choice(SERVER, text("schedule.form.server"), servers(draft.server()), draft.server());
        }
        gui.sharedHint(draft.server()).ifPresent(form::message);
        form.open(viewer, text(draft.plan() == null ? "schedule.form.next" : taskId == 0 ? "schedule.form.next-when" : "schedule.form.save"),
                text("gui.cancel"), response -> {
                    AtomicReference<TaskOptions> options = new AtomicReference<>();
                    if (!answers(kind, () -> options.set(kind.read(response)))) {
                        return;
                    }
                    TaskDraft entered = new TaskDraft(response.text(NAME).trim(),
                            anyServer ? orNull(response.choice(SERVER)) : draft.server(),
                            draft.plan(), draft.kind(), options.get());
                    Optional<ValidationError> problem = problem(entered, kind);
                    if (problem.isPresent()) {
                        askTask(entered, gui.error(problem.get()), then);
                    } else {
                        then.accept(entered);
                    }
                }, this::cancel);
    }

    /** Whether the kind managed to do that. If not, nothing is changed: without its options the task would lose them. */
    private boolean answers(TaskKind kind, Runnable question) {
        try {
            question.run();
            return true;
        } catch (Throwable e) {
            viewer.sendMessage(text("schedule.kind-broken"));
            cancel();
            return false;
        }
    }

    private Optional<ValidationError> problem(TaskDraft entered, TaskKind kind) {
        return gui.rules().checkTask(entered.name(), kind, entered.options())
                .or(() -> !gui.schedule().nameTaken(entered.name(), taskId) ? Optional.empty()
                        : problem("schedule.error.name-taken", entered.name()))
                // A one-time task that is over can still be renamed.
                .or(() -> taskId == 0 || entered.plan() instanceof SchedulePlan.Once ? Optional.empty()
                        : checkPlan(entered.plan(), entered));
    }

    private Optional<ValidationError> checkPlan(SchedulePlan plan, TaskDraft draft) {
        return gui.rules().kind(draft.kind()).flatMap(kind ->
                gui.rules().checkPlan(plan, kind, draft.options(), gui.schedule().now(), gui.schedule().zone())
                        .or(() -> gui.rules().checkStart(plan, kind, draft.server(),
                                gui.schedule().now(), gui.schedule().zone(), gui.schedule().quietUntil())));
    }

    // --- When -----------------------------------------------------------------------------

    private void askPlan(TaskDraft draft, PlanKind kind, GuiForm.Response values, Component error) {
        GuiForm.Builder form = GuiForm.builder(text("schedule.form.title.when", draft.name()));
        if (error != null) {
            form.message(error);
        }
        form.message(text("schedule.form.zone", gui.texts().clock(gui.schedule().now(), gui.schedule().zone()), gui.schedule().zone().getId()));
        switch (kind) {
            case EVERY -> form
                    .message(text("schedule.form.every-hint"))
                    .text("amount", text("schedule.form.every"), values.text("amount"), 4)
                    .choice("unit", text("schedule.form.unit"), List.of(
                            new GuiForm.Option("minutes", text("schedule.form.unit-minutes")),
                            new GuiForm.Option("hours", text("schedule.form.unit-hours"))), values.choice("unit"));
            case DAILY -> form.text("times", text("schedule.form.times"), values.text("times"), 200);
            case WEEKLY -> {
                for (DayOfWeek day : DayOfWeek.values()) {
                    form.toggle(id(day), Component.text(gui.texts().day(day)), values.toggle(id(day)));
                }
                form.text("times", text("schedule.form.times"), values.text("times"), 200);
            }
            case ONCE -> form
                    .text("date", text("schedule.form.date"), values.text("date"), 16)
                    .text("time", text("schedule.form.time-of-day"), values.text("time"), 16);
        }
        form.open(viewer, text(taskId == 0 ? "schedule.form.create" : "schedule.form.save"), text("gui.cancel"), response -> {
            Result<SchedulePlan> read = readPlan(kind, response);
            Optional<ValidationError> problem = read.problem().or(() -> checkPlan(read.value(), draft));
            if (problem.isPresent()) {
                askPlan(draft, kind, response, gui.error(problem.get()));
                return;
            }
            save(draft.withPlan(read.value()));
        }, this::cancel);
    }

    /** What was entered, or why it cannot be read. */
    private record Result<T>(T value, Optional<ValidationError> problem) {

        private static <T> Result<T> of(T value) {
            return new Result<>(value, Optional.empty());
        }
    }

    private static Result<SchedulePlan> readPlan(PlanKind kind, GuiForm.Response values) {
        switch (kind) {
            case EVERY -> {
                int minutes = ScheduleInput.number(values.text("amount")).orElse(0);
                if (minutes > 0 && minutes <= SchedulePlan.MAX_INTERVAL_MINUTES && "hours".equals(values.choice("unit"))) {
                    minutes *= 60;
                }
                return minutes < 1 || minutes > SchedulePlan.MAX_INTERVAL_MINUTES
                        ? new Result<>(null, problem("schedule.error.interval-unreadable")) : Result.of(new SchedulePlan.Every(minutes));
            }
            case DAILY -> {
                return ScheduleInput.times(values.text("times")).map(times -> Result.<SchedulePlan>of(new SchedulePlan.Daily(times)))
                        .orElseGet(() -> new Result<>(null, problem("schedule.error.times-unreadable")));
            }
            case WEEKLY -> {
                Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
                for (DayOfWeek day : DayOfWeek.values()) {
                    if (values.toggle(id(day))) {
                        days.add(day);
                    }
                }
                if (days.isEmpty()) {
                    return new Result<>(null, problem("schedule.error.no-day"));
                }
                return ScheduleInput.times(values.text("times")).map(times -> Result.<SchedulePlan>of(new SchedulePlan.Weekly(days, times)))
                        .orElseGet(() -> new Result<>(null, problem("schedule.error.times-unreadable")));
            }
            case ONCE -> {
                Optional<LocalDate> date = ScheduleInput.date(values.text("date"));
                Optional<List<LocalTime>> time = ScheduleInput.times(values.text("time")).filter(times -> times.size() == 1);
                if (date.isEmpty()) {
                    return new Result<>(null, problem("schedule.error.date-unreadable"));
                }
                return time.map(times -> Result.<SchedulePlan>of(new SchedulePlan.Once(LocalDateTime.of(date.get(), times.getFirst()))))
                        .orElseGet(() -> new Result<>(null, problem("schedule.error.times-unreadable")));
            }
        }
        throw new IllegalStateException("Unhandled plan " + kind);
    }

    /** A plan as the values of its form; usual ones for another kind of plan than the task has. */
    private Map<String, Object> values(SchedulePlan plan, PlanKind kind) {
        Map<String, Object> values = new HashMap<>();
        values.put("amount", "30");
        values.put("unit", "minutes");
        values.put("times", "04:00");
        values.put("time", "20:00");
        LocalDate tomorrow = gui.schedule().now().atZone(gui.schedule().zone()).toLocalDate().plusDays(1);
        values.put("date", ScheduleInput.format(tomorrow, locale()));
        if (plan != null && PlanKind.of(plan) == kind) {
            switch (plan) {
                case SchedulePlan.Every every -> {
                    boolean hours = every.minutes() % 60 == 0;
                    values.put("amount", String.valueOf(hours ? every.minutes() / 60 : every.minutes()));
                    values.put("unit", hours ? "hours" : "minutes");
                }
                case SchedulePlan.Daily daily -> values.put("times", join(daily.times()));
                case SchedulePlan.Weekly weekly -> {
                    weekly.days().forEach(day -> values.put(id(day), true));
                    values.put("times", join(weekly.times()));
                }
                case SchedulePlan.Once once -> {
                    values.put("date", ScheduleInput.format(once.at().toLocalDate(), locale()));
                    values.put("time", once.at().toLocalTime().toString());
                }
            }
        }
        return values;
    }

    private static String join(List<LocalTime> times) {
        return String.join(", ", times.stream().map(LocalTime::toString).toList());
    }

    // --- Small things ----------------------------------------------------------------------------

    private static Optional<ValidationError> problem(String key, Object... args) {
        return Optional.of(ValidationError.of(ActionResult.FailureReason.VALIDATION, MessageKey.of(key), args));
    }

    private List<GuiForm.Option> servers(String current) {
        Set<String> names = new TreeSet<>(gui.network().servers().stream().filter(NetworkServer::universalAdmin).map(NetworkServer::name).toList());
        names.add(gui.network().serverName());
        if (current != null) {
            names.add(current);
        }
        List<GuiForm.Option> options = new ArrayList<>();
        options.add(new GuiForm.Option(ALL, text("schedule.form.all-servers")));
        names.forEach(name -> options.add(new GuiForm.Option(name, Component.text(name))));
        return options;
    }

    private static String orNull(String choice) {
        return choice.isEmpty() || choice.equals(ALL) ? null : choice;
    }

    private static String id(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private Locale locale() {
        String language = LocaleScope.current();
        return Locale.forLanguageTag((language == null ? gui.settings().get(CoreSettings.LANGUAGE) : language).replace('_', '-'));
    }

    private Component text(String key, Object... args) {
        return gui.text(key, args);
    }
}
