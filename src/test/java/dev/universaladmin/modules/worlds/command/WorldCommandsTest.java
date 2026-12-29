package dev.universaladmin.modules.worlds.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.command.AdminCommand;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.worlds.WeatherState;
import dev.universaladmin.modules.worlds.WorldInfoService;
import dev.universaladmin.modules.worlds.action.SetWorldWeatherInput;
import dev.universaladmin.modules.worlds.action.WorldActionIds;
import dev.universaladmin.scheduler.ImmediateScheduler;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.ConsoleCommandSender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** World names may contain spaces - a command line cannot tell them from arguments, the list of worlds can. */
class WorldCommandsTest {

    private final ActionExecutor executor = mock(ActionExecutor.class);
    private final AdminCommand command = WorldCommands.all(new WorldInfoService()).stream()
            .filter(candidate -> candidate.name().equals("world")).findFirst().orElseThrow();
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        World world = world("world");
        World spaced = world("My Old World");
        bukkit = Mockito.mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getWorlds).thenReturn(List.of(world, spaced));
        bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
        bukkit.when(() -> Bukkit.getWorld("My Old World")).thenReturn(spaced);
        when(executor.execute(any(), any(), any())).thenReturn(CompletableFuture.completedFuture(ActionResult.success(null)));
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    @Test
    void aWorldWithSpacesInItsNameCanBeChanged() {
        command.execute(invocation("My", "Old", "World", "weather", "rain"));

        verify(executor).execute(eq(WorldActionIds.SET_WEATHER), any(), eq(new SetWorldWeatherInput("My Old World", WeatherState.RAIN)));
    }

    @Test
    void anUnknownWorldChangesNothing() {
        command.execute(invocation("My", "weather", "rain"));

        verify(executor, never()).execute(any(), any(), any());
    }

    @Test
    void completionGoesOnInsideAName() {
        assertTrue(command.complete(invocation("My")).contains("My Old World"));
        assertEquals(List.of("Old World"), command.complete(invocation("My", "O")));
        assertEquals(List.of("World"), command.complete(invocation("My", "Old", "")));
        assertTrue(command.complete(invocation("My", "Old", "World", "")).contains("gamerule"));
        assertEquals(List.of(), command.complete(invocation("nowhere", "")));
        assertTrue(command.complete(invocation("world", "weather", "")).contains("thunder"));
    }

    private CommandInvocation invocation(String... args) {
        return new CommandInvocation(mock(ConsoleCommandSender.class), Actor.console(), "admin world", List.of(args),
                new CommandInvocation.CommandEnvironment(
                        RealMessages.load("en_US"), executor, new ImmediateScheduler(), Logger.getAnonymousLogger()));
    }

    private static World world(String name) {
        World world = mock(World.class);
        when(world.getName()).thenReturn(name);
        return world;
    }
}
