package dev.universaladmin.modules.worlds.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.worlds.WeatherState;
import dev.universaladmin.modules.worlds.WorldsPermissions;
import dev.universaladmin.modules.worlds.action.SetWorldDifficultyInput;
import dev.universaladmin.modules.worlds.action.SetWorldTimeInput;
import dev.universaladmin.modules.worlds.action.SetWorldWeatherInput;
import dev.universaladmin.schedule.RecordedStart;
import dev.universaladmin.schedule.TaskOptions;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class WorldSettingsTaskTest {

    private final MessageService messages = RealMessages.load("en_US");
    private final WorldSettingsTask task = new WorldSettingsTask(messages);
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        World overworld = world("world", World.Environment.NORMAL);
        World nether = world("world_nether", World.Environment.NETHER);
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getWorlds).thenReturn(List.of(overworld, nether));
        bukkit.when(() -> Bukkit.getWorld("world_nether")).thenReturn(nether);
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    @Test
    void timeAndWeatherLeaveOutWorldsWithoutASky() {
        RecordedStart start = new RecordedStart(TaskOptions.NONE.with("time", "night").with("weather", "rain"), Duration.ZERO);

        assertEquals("1 world(s) changed", task.start(start).outcome().join().text(messages));
        assertEquals(List.of(new SetWorldTimeInput("world", 13000), new SetWorldWeatherInput("world", WeatherState.RAIN)), start.inputs);
    }

    @Test
    void theDifficultyIsForAllOfThem() {
        RecordedStart start = new RecordedStart(TaskOptions.NONE.with("time", "day").with("difficulty", "hard"), Duration.ZERO);

        assertEquals("2 world(s) changed", task.start(start).outcome().join().text(messages));
        assertEquals(List.of(new SetWorldTimeInput("world", 1000), new SetWorldDifficultyInput("world", Difficulty.HARD),
                new SetWorldDifficultyInput("world_nether", Difficulty.HARD)), start.inputs);
    }

    @Test
    void aWorldThatIsGoneIsNamed() {
        RecordedStart start = new RecordedStart(TaskOptions.NONE.with("time", "day").with("world", "event"), Duration.ZERO);

        assertEquals("<red>There is no world <white>event</white> here.", task.start(start).outcome().join().text(messages));
        assertTrue(start.actions.isEmpty());
    }

    @Test
    void needsThePermissionOfWhatIsChosenAndSomethingHasToBe() {
        TaskOptions nothing = task.read(GuiForm.Response.of(Map.of("world", "*", "time", "keep", "weather", "keep", "difficulty", "keep")));
        assertEquals(TaskOptions.NONE, nothing);
        assertTrue(task.check(nothing).isPresent());

        TaskOptions weather = nothing.with("weather", "thunder");
        assertTrue(task.check(weather).isEmpty());
        assertEquals(List.of(WorldsPermissions.WEATHER), task.permissions(weather));
    }

    @Test
    void whatItDoesInWords() {
        TaskOptions night = TaskOptions.NONE.with("time", "night").with("weather", "rain").with("difficulty", "hard");

        assertEquals("World: time night, weather Rain, difficulty Hard (all worlds)", task.summary(night));
        assertEquals("Welt: Tageszeit Nacht, Wetter Regen, Schwierigkeit Schwer (alle Welten)",
                LocaleScope.call("de_DE", () -> task.summary(night)));
    }

    private static World world(String name, World.Environment environment) {
        World world = mock(World.class);
        when(world.getName()).thenReturn(name);
        when(world.getEnvironment()).thenReturn(environment);
        return world;
    }
}
