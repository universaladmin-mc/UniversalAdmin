package dev.universaladmin.modules.schedule.gui;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.localization.GameNames;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.schedule.ScheduleInput;
import dev.universaladmin.modules.schedule.SchedulePlan;
import dev.universaladmin.modules.schedule.ScheduledTask;
import dev.universaladmin.modules.schedule.TaskAction;
import dev.universaladmin.modules.schedule.TaskDraft;
import dev.universaladmin.modules.schedule.TaskKind;
import dev.universaladmin.modules.schedule.action.ScheduleActions;
import dev.universaladmin.network.NetworkServer;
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
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Creating and editing a task, one question at a time: what should happen
 * (a form per {@link TaskKind}), then when (the {@link PlanPage}, a form per
 * kind of plan). Whatever cannot be used brings the same form back with
 * everything that was typed and the reason on top - nothing has to be
 * entered twice.
 */
final class TaskForms {

    static final List<Integer> DEFAULT_WARNINGS = List.of(900, 300, 60, 10);
    static final int DEFAULT_CLEAR_WARNING = 30;

    /** What a time of the day in the form means in ticks. */
    private static final Map<String, Long> TIMES = Map.of("day", 1000L, "noon", 6000L, "evening", 12000L, "night", 13000L, "midnight", 18000L);
    private static final List<String> TIME_ORDER = List.of("day", "noon", "evening", "night", "midnight");
    private static final List<String> SOUNDS = List.of("block.note_block.bell", "block.note_block.pling",
            "entity.experience_orb.pickup", "entity.player.levelup", "ui.toast.challenge_complete");

    private static final String KEEP = "keep";
    private static final String ALL = "*";
    private static final int NAME_LENGTH = ScheduledTask.MAX_NAME_LENGTH;
    private static final int TEXT_LENGTH = 8000;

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

    TaskForms(ScheduleGui gui, Player viewer) {
        this(gui, viewer, 0);
    }

    TaskForms(ScheduleGui gui, Player viewer, long taskId) {
        this.gui = gui;
        this.viewer = viewer;
        this.taskId = taskId;
    }

    // --- The way through ------------------------------------------------------------

    /** A new task of this kind, with usual values to start from. */
    void create(TaskKind kind) {
        create(new TaskDraft("", null, null, usual(kind)));
    }

    /** A new task that is filled in already. */
    void create(TaskDraft draft) {
        askAction(draft, GuiForm.Response.of(values(draft)), null, filled -> {
            if (filled.plan() == null) {
                new PlanPage(gui, this, filled).open(viewer);
            } else {
                askPlan(filled, PlanKind.of(filled.plan()));
            }
        });
    }

    void editAction(TaskDraft draft) {
        askAction(draft, GuiForm.Response.of(values(draft)), null, this::save);
    }

    void editPlan(TaskDraft draft) {
        new PlanPage(gui, this, draft).open(viewer);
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
            gui.run(viewer, ScheduleActions.EDIT, new ScheduleActions.EditInput(taskId, draft), () -> gui.openTask(viewer, taskId));
        }
    }

    // --- What should happen ------------------------------------------------------------

    private void askAction(TaskDraft draft, GuiForm.Response values, Component error, Consumer<TaskDraft> then) {
        TaskKind kind = draft.action().kind();
        GuiForm.Builder form = GuiForm.builder(text("schedule.form.title-" + (taskId == 0 ? "new" : "edit"),
                gui.messages().get(MessageKey.of(kind.messageKey() + ".name"))));
        if (error != null) {
            form.message(error);
        }
        String hint = "schedule.form.hint." + kind.id();
        if (gui.messages().has(MessageKey.of(hint))) {
            form.message(text(hint));
        }
        if (kind == TaskKind.RESTART && !gui.restartScript().exists()) {
            form.message(text("schedule.form.no-restart-script", gui.restartScript().script()));
        }
        form.text("name", text("schedule.form.name"), values.text("name"), NAME_LENGTH);
        inputs(form, kind, values);
        if (gui.network().enabled()) {
            form.choice("server", text("schedule.form.server"), servers(values.choice("server")), values.choice("server"));
        }
        form.open(viewer, text(draft.plan() == null ? "schedule.form.next" : taskId == 0 ? "schedule.form.next-when" : "schedule.form.save"),
                text("gui.cancel"), response -> {
                    Result<TaskAction> read = read(kind, response);
                    String name = response.text("name").trim();
                    Optional<ValidationError> problem = read.problem()
                            .or(() -> gui.rules().checkAction(name, read.value()))
                            .or(() -> !gui.schedule().nameTaken(name, taskId) ? Optional.empty() : problem("schedule.error.name-taken", name))
                            // A one-time task that is over can still be renamed.
                            .or(() -> taskId == 0 || draft.plan() instanceof SchedulePlan.Once ? Optional.empty()
                                    : gui.rules().checkPlan(draft.plan(), read.value(), gui.schedule().now(), gui.schedule().zone()));
                    if (problem.isPresent()) {
                        askAction(draft, response, error(problem.get()), then);
                        return;
                    }
                    String server = gui.network().enabled() ? orNull(response.choice("server")) : draft.server();
                    then.accept(new TaskDraft(name, server, draft.plan(), read.value()));
                }, this::cancel);
    }

    private void inputs(GuiForm.Builder form, TaskKind kind, GuiForm.Response values) {
        switch (kind) {
            case ANNOUNCEMENT -> form
                    .choice("channel", text("schedule.form.channel"), options("schedule.form.channel-", "chat", "title", "actionbar"),
                            values.choice("channel"))
                    .multilineText("texts", text("schedule.form.texts"), values.text("texts"), TEXT_LENGTH, 6)
                    .choice("order", text("schedule.form.order"), options("schedule.form.order-", "in_turn", "random"), values.choice("order"))
                    .number("min_players", text("schedule.form.min-players"), 1, 50, 1, Math.max(1, values.number("min_players")))
                    .choice("sound", text("schedule.form.sound"), sounds(), values.choice("sound"));
            case RESTART, STOP -> form.text("warnings", text("schedule.form.warnings"), values.text("warnings"), 128);
            case MAINTENANCE -> form
                    .choice("on", text("schedule.form.maintenance"), options("schedule.form.maintenance-", "on", "off"), values.choice("on"))
                    .toggle("kick", text("schedule.form.kick"), values.toggle("kick"))
                    .text("reason", text("schedule.form.reason"), values.text("reason"), 200);
            case CLEAR_CHAT -> {
            }
            case CLEAR_ENTITIES -> form
                    .choice("group", text("schedule.form.group"), groups(), values.choice("group"))
                    .choice("world", text("schedule.form.world"), worlds(values.choice("world")), values.choice("world"))
                    .number("warn", text("schedule.form.warn-seconds"), 0, 300, 10, values.number("warn"));
            case WORLD -> form
                    .choice("world", text("schedule.form.world"), worlds(values.choice("world")), values.choice("world"))
                    .choice("time", text("schedule.form.time"), times(), values.choice("time"))
                    .choice("weather", text("schedule.form.weather"),
                            options("schedule.form.weather-", KEEP, "clear", "rain", "thunder"), values.choice("weather"))
                    .choice("difficulty", text("schedule.form.difficulty"), difficulties(), values.choice("difficulty"));
            case COMMANDS -> form.multilineText("commands", text("schedule.form.commands"), values.text("commands"), TEXT_LENGTH, 5);
        }
    }

    /** What was entered, or why it cannot be read. */
    private record Result<T>(T value, Optional<ValidationError> problem) {

        private static <T> Result<T> of(T value) {
            return new Result<>(value, Optional.empty());
        }
    }

    private Result<TaskAction> read(TaskKind kind, GuiForm.Response values) {
        return switch (kind) {
            case ANNOUNCEMENT -> Result.of(new TaskAction.Announcement(
                    constant(TaskAction.Channel.class, values.choice("channel"), TaskAction.Channel.CHAT),
                    ScheduleInput.lines(values.text("texts")),
                    constant(TaskAction.Order.class, values.choice("order"), TaskAction.Order.IN_TURN),
                    Math.max(1, Math.round(values.number("min_players"))),
                    KEEP.equals(values.choice("sound")) ? null : orNull(values.choice("sound"))));
            case RESTART, STOP -> ScheduleInput.warnings(values.text("warnings"))
                    .map(warnings -> Result.<TaskAction>of(new TaskAction.Shutdown(kind == TaskKind.RESTART, warnings)))
                    .orElseGet(() -> new Result<>(null, problem("schedule.error.warnings-unreadable")));
            case MAINTENANCE -> Result.of(new TaskAction.Maintenance(!"off".equals(values.choice("on")), values.toggle("kick"),
                    values.textOrNull("reason")));
            case CLEAR_CHAT -> Result.of(new TaskAction.ClearChat());
            case CLEAR_ENTITIES -> Result.of(new TaskAction.ClearEntities(
                    constant(TaskAction.EntityGroup.class, values.choice("group"), TaskAction.EntityGroup.ITEMS),
                    orNull(values.choice("world")), Math.round(values.number("warn"))));
            case WORLD -> Result.of(new TaskAction.WorldSettings(orNull(values.choice("world")), ticks(values.choice("time")),
                    constant(TaskAction.Weather.class, values.choice("weather"), null),
                    constant(Difficulty.class, values.choice("difficulty"), null)));
            case COMMANDS -> Result.of(new TaskAction.Commands(ScheduleInput.lines(values.text("commands")).stream()
                    .map(command -> command.startsWith("/") ? command.substring(1).trim() : command)
                    .filter(command -> !command.isEmpty()).toList()));
        };
    }

    private static TaskAction usual(TaskKind kind) {
        return switch (kind) {
            case ANNOUNCEMENT -> new TaskAction.Announcement(TaskAction.Channel.CHAT, List.of(), TaskAction.Order.IN_TURN, 1, null);
            case RESTART, STOP -> new TaskAction.Shutdown(kind == TaskKind.RESTART, DEFAULT_WARNINGS);
            case MAINTENANCE -> new TaskAction.Maintenance(true, true, null);
            case CLEAR_CHAT -> new TaskAction.ClearChat();
            case CLEAR_ENTITIES -> new TaskAction.ClearEntities(TaskAction.EntityGroup.ITEMS, null, DEFAULT_CLEAR_WARNING);
            case WORLD -> new TaskAction.WorldSettings(null, null, null, null);
            case COMMANDS -> new TaskAction.Commands(List.of());
        };
    }

    /** A draft as the values of its form. */
    private Map<String, Object> values(TaskDraft draft) {
        Map<String, Object> values = new HashMap<>();
        values.put("name", draft.name().isEmpty()
                ? gui.messages().get(MessageKey.of(draft.action().kind().messageKey() + ".name")) : draft.name());
        values.put("server", draft.server() == null ? ALL : draft.server());
        switch (draft.action()) {
            case TaskAction.Announcement announcement -> {
                values.put("channel", id(announcement.channel()));
                values.put("texts", String.join("\n", announcement.texts()));
                values.put("order", id(announcement.order()));
                values.put("min_players", announcement.minPlayers());
                values.put("sound", announcement.sound() == null ? KEEP : announcement.sound());
            }
            case TaskAction.Shutdown shutdown -> values.put("warnings", ScheduleInput.formatWarnings(shutdown.warnings()));
            case TaskAction.Maintenance maintenance -> {
                values.put("on", maintenance.on() ? "on" : "off");
                values.put("kick", maintenance.kick());
                values.put("reason", maintenance.reason() == null ? "" : maintenance.reason());
            }
            case TaskAction.ClearChat ignored -> {
            }
            case TaskAction.ClearEntities clear -> {
                values.put("group", id(clear.group()));
                values.put("world", clear.world() == null ? ALL : clear.world());
                values.put("warn", clear.warnSeconds());
            }
            case TaskAction.WorldSettings world -> {
                values.put("world", world.world() == null ? ALL : world.world());
                values.put("time", world.time() == null ? KEEP : TIMES.entrySet().stream()
                        .filter(entry -> entry.getValue().equals(world.time())).map(Map.Entry::getKey).findFirst().orElse(KEEP));
                values.put("weather", world.weather() == null ? KEEP : id(world.weather()));
                values.put("difficulty", world.difficulty() == null ? KEEP : id(world.difficulty()));
            }
            case TaskAction.Commands commands -> values.put("commands", String.join("\n", commands.commands()));
        }
        return values;
    }

    // --- When -----------------------------------------------------------------------------

    private void askPlan(TaskDraft draft, PlanKind kind, GuiForm.Response values, Component error) {
        GuiForm.Builder form = GuiForm.builder(text("schedule.form.title-when", draft.name()));
        if (error != null) {
            form.message(error);
        }
        form.message(text("schedule.form.zone", gui.texts().clock(gui.schedule().now(), gui.schedule().zone()), gui.schedule().zone().getId()));
        switch (kind) {
            case EVERY -> form
                    .message(text("schedule.form.every-hint"))
                    .text("amount", text("schedule.form.every"), values.text("amount"), 4)
                    .choice("unit", text("schedule.form.unit"), options("schedule.form.unit-", "minutes", "hours"), values.choice("unit"));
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
            Optional<ValidationError> problem = read.problem().or(() ->
                    gui.rules().checkPlan(read.value(), draft.action(), gui.schedule().now(), gui.schedule().zone()));
            if (problem.isPresent()) {
                askPlan(draft, kind, response, error(problem.get()));
                return;
            }
            save(draft.withPlan(read.value()));
        }, this::cancel);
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

    // --- Options ------------------------------------------------------------------------------

    private List<GuiForm.Option> options(String prefix, String... ids) {
        List<GuiForm.Option> options = new ArrayList<>();
        for (String id : ids) {
            options.add(new GuiForm.Option(id, text(prefix + id.replace('_', '-'))));
        }
        return options;
    }

    private List<GuiForm.Option> sounds() {
        List<GuiForm.Option> options = new ArrayList<>(options("schedule.form.sound-", "none"));
        options.set(0, new GuiForm.Option(KEEP, options.getFirst().label()));
        for (int i = 0; i < SOUNDS.size(); i++) {
            options.add(new GuiForm.Option(SOUNDS.get(i), text("schedule.form.sound-" + (i + 1))));
        }
        return options;
    }

    private List<GuiForm.Option> groups() {
        List<GuiForm.Option> options = new ArrayList<>();
        for (TaskAction.EntityGroup group : TaskAction.EntityGroup.values()) {
            options.add(new GuiForm.Option(id(group), Component.text(gui.texts().group(group))));
        }
        return options;
    }

    /** The worlds of this server - and {@code current}, which may be one of another server. */
    private List<GuiForm.Option> worlds(String current) {
        Set<String> names = new TreeSet<>(Bukkit.getWorlds().stream().map(World::getName).toList());
        return named(names, current, text("schedule.all-worlds"));
    }

    private List<GuiForm.Option> servers(String current) {
        Set<String> names = new TreeSet<>(gui.network().servers().stream().filter(NetworkServer::universalAdmin).map(NetworkServer::name).toList());
        names.add(gui.network().serverName());
        return named(names, current, text("schedule.form.all-servers"));
    }

    private static List<GuiForm.Option> named(Set<String> names, String current, Component all) {
        if (!current.isEmpty() && !current.equals(ALL)) {
            names.add(current);
        }
        List<GuiForm.Option> options = new ArrayList<>();
        options.add(new GuiForm.Option(ALL, all));
        names.forEach(name -> options.add(new GuiForm.Option(name, Component.text(name))));
        return options;
    }

    private List<GuiForm.Option> times() {
        List<GuiForm.Option> options = new ArrayList<>();
        options.add(new GuiForm.Option(KEEP, text("schedule.form.keep")));
        TIME_ORDER.forEach(id -> options.add(new GuiForm.Option(id, text("schedule.form.time-" + id))));
        return options;
    }

    private List<GuiForm.Option> difficulties() {
        List<GuiForm.Option> options = new ArrayList<>();
        options.add(new GuiForm.Option(KEEP, text("schedule.form.keep")));
        for (Difficulty difficulty : Difficulty.values()) {
            options.add(new GuiForm.Option(id(difficulty), GameNames.difficulty(difficulty)));
        }
        return options;
    }

    // --- Small things ----------------------------------------------------------------------------

    private Component error(ValidationError error) {
        return gui.text(error.messageKey().value(), error.messageArgs().toArray());
    }

    private static Optional<ValidationError> problem(String key, Object... args) {
        return Optional.of(ValidationError.of(ActionResult.FailureReason.VALIDATION, MessageKey.of(key), args));
    }

    private static Long ticks(String time) {
        return TIMES.get(time);
    }

    private static String orNull(String choice) {
        return choice.isEmpty() || choice.equals(ALL) ? null : choice;
    }

    private static String id(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private static <E extends Enum<E>> E constant(Class<E> type, String id, E missing) {
        for (E value : type.getEnumConstants()) {
            if (id(value).equals(id)) {
                return value;
            }
        }
        return missing;
    }

    private Locale locale() {
        String language = LocaleScope.current();
        return Locale.forLanguageTag((language == null ? gui.settings().get(CoreSettings.LANGUAGE) : language).replace('_', '-'));
    }

    private Component text(String key, Object... args) {
        return gui.text(key, args);
    }
}
