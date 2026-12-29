package dev.universaladmin.modules.worlds.task;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.localization.GameNames;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.worlds.WeatherState;
import dev.universaladmin.modules.worlds.WorldsPermissions;
import dev.universaladmin.modules.worlds.action.SetWorldDifficultyInput;
import dev.universaladmin.modules.worlds.action.SetWorldTimeInput;
import dev.universaladmin.modules.worlds.action.SetWorldWeatherInput;
import dev.universaladmin.modules.worlds.action.WorldActionIds;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.schedule.CoreTaskKind;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.schedule.TaskRun;
import dev.universaladmin.schedule.TaskStart;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.Material;
import org.bukkit.World;

/** Time, weather and difficulty of one world or all of them; what is not chosen stays as it is. */
public final class WorldSettingsTask extends CoreTaskKind {

    /** The times of day {@code /time set} knows by name, and two more. */
    private enum TimeOfDay {
        DAY(1000), NOON(6000), EVENING(12000), NIGHT(13000), MIDNIGHT(18000);

        private final long ticks;

        TimeOfDay(long ticks) {
            this.ticks = ticks;
        }
    }

    static final String WORLD = "world";
    static final String TIME = "time";
    static final String WEATHER = "weather";
    static final String DIFFICULTY = "difficulty";

    public WorldSettingsTask(MessageService messages) {
        super("world", Material.GRASS_BLOCK, "worlds.task", messages);
    }

    // --- What is entered ------------------------------------------------------------

    @Override
    public void form(GuiForm.Builder form, TaskOptions values) {
        form.message(text("worlds.task.hint"))
                .choice(WORLD, text("worlds.task.world"), worlds(text("worlds.task.all-worlds"), values.text(WORLD)), values.text(WORLD))
                .choice(TIME, text("worlds.task.time"),
                        orKeep(text("worlds.task.keep"), choices("worlds.task.times", ids(TimeOfDay.values()))), values.text(TIME))
                .choice(WEATHER, text("worlds.gui.field.weather"),
                        orKeep(text("worlds.task.keep"), choices("worlds.gui.weather", ids(WeatherState.values()))), values.text(WEATHER))
                .choice(DIFFICULTY, text("worlds.gui.field.difficulty"),
                        orKeep(text("worlds.task.keep"), difficulties()), values.text(DIFFICULTY));
    }

    private static List<GuiForm.Option> difficulties() {
        return Arrays.stream(Difficulty.values())
                .map(difficulty -> new GuiForm.Option(id(difficulty), GameNames.difficulty(difficulty))).toList();
    }

    @Override
    public TaskOptions read(GuiForm.Response response) {
        TaskOptions options = TaskOptions.NONE;
        for (String key : List.of(WORLD, TIME, WEATHER, DIFFICULTY)) {
            options = options.with(key, chosen(response, key));
        }
        return options;
    }

    @Override
    public Optional<ValidationError> check(TaskOptions options) {
        return permissions(options).isEmpty() ? invalid("worlds.task.nothing-chosen") : Optional.empty();
    }

    // --- What people read ---------------------------------------------------------------

    @Override
    public String summary(TaskOptions options) {
        List<String> parts = new ArrayList<>();
        time(options).ifPresent(time -> parts.add(plain("worlds.task.what-time", plain("worlds.task.times." + id(time)))));
        weather(options).ifPresent(weather -> parts.add(plain("worlds.task.what-weather", plain("worlds.gui.weather." + id(weather)))));
        difficulty(options).ifPresent(difficulty ->
                parts.add(plain("worlds.task.what-difficulty", plain("worlds.difficulty." + id(difficulty)))));
        return plain("worlds.task.what", String.join(", ", parts),
                options.text(WORLD).isEmpty() ? plain("worlds.task.all-worlds") : options.text(WORLD));
    }

    @Override
    public List<PermissionNode> permissions(TaskOptions options) {
        List<PermissionNode> needed = new ArrayList<>();
        time(options).ifPresent(time -> needed.add(WorldsPermissions.TIME));
        weather(options).ifPresent(weather -> needed.add(WorldsPermissions.WEATHER));
        difficulty(options).ifPresent(difficulty -> needed.add(WorldsPermissions.DIFFICULTY));
        return needed;
    }

    // --- Running ----------------------------------------------------------------------------

    @Override
    public TaskRun start(TaskStart start) {
        TaskOptions options = start.options();
        String name = options.text(WORLD);
        List<World> worlds = new ArrayList<>();
        if (name.isEmpty()) {
            worlds.addAll(Bukkit.getWorlds());
        } else if (Bukkit.getWorld(name) instanceof World world) {
            worlds.add(world);
        } else {
            return TaskRun.of(TaskOutcome.failed(MessageKey.of("worlds.task.no-world"), name));
        }
        if (name.isEmpty() && difficulty(options).isEmpty()) {
            // Only the overworld has a time of day and weather; "all worlds" leaves the others out.
            worlds.removeIf(world -> world.getEnvironment() != World.Environment.NORMAL);
        }
        TaskOutcome done = TaskOutcome.done(MessageKey.of("worlds.task.done"), worlds.size());
        CompletableFuture<TaskOutcome> all = CompletableFuture.completedFuture(done);
        for (World world : worlds) {
            for (CompletableFuture<TaskOutcome> change : change(start, world, done)) {
                all = all.thenCombine(change, (first, second) -> first.status() == TaskOutcome.Status.FAILED ? first : second);
            }
        }
        return TaskRun.of(all);
    }

    private static List<CompletableFuture<TaskOutcome>> change(TaskStart start, World world, TaskOutcome done) {
        TaskOptions options = start.options();
        List<CompletableFuture<TaskOutcome>> changes = new ArrayList<>();
        if (!options.text(WORLD).isEmpty() || world.getEnvironment() == World.Environment.NORMAL) {
            time(options).ifPresent(time -> changes.add(
                    run(start, WorldActionIds.SET_TIME, new SetWorldTimeInput(world.getName(), time.ticks), done)));
            weather(options).ifPresent(weather -> changes.add(
                    run(start, WorldActionIds.SET_WEATHER, new SetWorldWeatherInput(world.getName(), weather), done)));
        }
        difficulty(options).ifPresent(difficulty -> changes.add(
                run(start, WorldActionIds.SET_DIFFICULTY, new SetWorldDifficultyInput(world.getName(), difficulty), done)));
        return changes;
    }

    private static <I> CompletableFuture<TaskOutcome> run(TaskStart start, ActionId action, I input, TaskOutcome done) {
        return start.run(action, input).thenApply(result -> TaskOutcome.from(result, changed -> done));
    }

    // --- Reading the options --------------------------------------------------------------------

    private static Optional<TimeOfDay> time(TaskOptions options) {
        return constant(TimeOfDay.values(), options.text(TIME));
    }

    private static Optional<WeatherState> weather(TaskOptions options) {
        return constant(WeatherState.values(), options.text(WEATHER));
    }

    private static Optional<Difficulty> difficulty(TaskOptions options) {
        return constant(Difficulty.values(), options.text(DIFFICULTY));
    }

    private static <E extends Enum<E>> Optional<E> constant(E[] values, String id) {
        return Arrays.stream(values).filter(value -> id(value).equals(id)).findFirst();
    }

    private static String[] ids(Enum<?>[] values) {
        return Arrays.stream(values).map(WorldSettingsTask::id).toArray(String[]::new);
    }

    private static String id(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
