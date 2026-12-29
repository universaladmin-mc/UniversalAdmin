package dev.universaladmin.modules.performance.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.command.AdminCommand;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.performance.EntityGroup;
import dev.universaladmin.modules.performance.EntityOverviewSnapshot;
import dev.universaladmin.modules.performance.PerformanceSamplingService;
import dev.universaladmin.modules.performance.PerformanceSamplingService.ClearPreview;
import dev.universaladmin.modules.performance.action.ClearEntitiesAction;
import dev.universaladmin.modules.performance.action.ClearEntitiesInput;
import dev.universaladmin.scheduler.ImmediateScheduler;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

class PerformanceCommandsTest {

    private final ActionExecutor executor = mock(ActionExecutor.class);
    private final PerformanceSamplingService sampling = mock(PerformanceSamplingService.class);
    private final ConsoleCommandSender console = mock(ConsoleCommandSender.class);
    private final AdminCommand command = PerformanceCommands.all(sampling).stream()
            .filter(candidate -> candidate.name().equals("entities")).findFirst().orElseThrow();
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        World spaced = mock(World.class);
        when(spaced.getName()).thenReturn("My World");
        bukkit = Mockito.mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getWorlds).thenReturn(List.of(spaced));
        bukkit.when(() -> Bukkit.getWorld("My World")).thenReturn(spaced);
        when(sampling.previewClear(any(), any())).thenReturn(new ClearPreview(1234, 0));
        when(sampling.entityOverview()).thenReturn(EntityOverviewSnapshot.EMPTY);
        when(executor.execute(any(), any(), any())).thenReturn(CompletableFuture.completedFuture(ActionResult.success(1)));
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    @Test
    void aWorldWithASpaceInItsNameCanBeCleared() {
        command.execute(invocation("clear", "zombie", "My", "World", "confirm"));

        verify(executor).execute(eq(ClearEntitiesAction.ID), any(), eq(new ClearEntitiesInput(Set.of(EntityType.ZOMBIE), "My World")));
    }

    @Test
    void aTypoInTheWorldNeverClearsAllWorlds() {
        command.execute(invocation("clear", "zombie", "wrld", "confirm"));

        verify(executor, never()).execute(any(), any(), any());
    }

    @Test
    void withoutConfirmThereIsOnlyThePreview() {
        command.execute(invocation("clear", "zombie", "My", "World"));

        verify(executor, never()).execute(any(), any(), any());
        verify(sampling).previewClear(Set.of(EntityType.ZOMBIE), "My World");
        // the count, and how to go on
        verify(console, times(2)).sendMessage(any(Component.class));
    }

    @Test
    void theGroupsOfTheMenuHaveAName() {
        command.execute(invocation("clear", "Monsters", "confirm"));

        verify(executor).execute(eq(ClearEntitiesAction.ID), any(), eq(new ClearEntitiesInput(EntityGroup.MONSTERS.types(), null)));
        assertTrue(command.complete(invocation("clear", "")).containsAll(List.of("all", "items", "monsters", "animals", "minecarts")));
    }

    @Test
    void thePreviewSaysHowManyMonstersWouldNeverDespawn() {
        when(sampling.previewClear(any(), any())).thenReturn(new ClearPreview(1234, 56));
        command.execute(invocation("clear", "zombie", "My", "World"));

        ArgumentCaptor<Component> lines = ArgumentCaptor.forClass(Component.class);
        verify(console, times(3)).sendMessage(lines.capture());
        assertTrue(lines.getAllValues().stream().map(PlainTextComponentSerializer.plainText()::serialize)
                .anyMatch(line -> line.contains("would never despawn: 56")), lines.getAllValues()::toString);
    }

    @Test
    void completionKnowsWhenTheWorldIsComplete() {
        assertTrue(command.complete(invocation("clear", "zombie", "")).contains("My World"));
        assertEquals(List.of("World"), command.complete(invocation("clear", "zombie", "My", "")));
        assertEquals(List.of("confirm"), command.complete(invocation("clear", "zombie", "My", "World", "")));
    }

    private CommandInvocation invocation(String... args) {
        return new CommandInvocation(console, Actor.console(), "admin entities", List.of(args),
                new CommandInvocation.CommandEnvironment(
                        RealMessages.load("en_US"), executor, new ImmediateScheduler(), Logger.getAnonymousLogger()));
    }
}
