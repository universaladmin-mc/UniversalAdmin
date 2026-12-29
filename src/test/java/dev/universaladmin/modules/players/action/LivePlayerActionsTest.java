package dev.universaladmin.modules.players.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.backup.InventoryBackups;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.modules.players.inventory.FakeItem;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** What the actions do with the state the player is in - dead, carrying a passenger, holding an item on the cursor. */
class LivePlayerActionsTest {

    private static final TaskScheduler IMMEDIATE = new TaskScheduler() {
        @Override
        public <T> CompletableFuture<T> supplyAsync(Supplier<T> task) {
            return CompletableFuture.completedFuture(task.get());
        }

        @Override
        public CompletableFuture<Void> runAsync(Runnable task) {
            task.run();
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void runOnMainThread(Runnable task) {
            task.run();
        }

        @Override
        public void close() {
        }
    };

    private static final ActionContext CONTEXT = new ActionContext(Actor.console(), Source.SYSTEM);

    private final UUID id = UUID.randomUUID();
    private final Player player = mock(Player.class);
    private final World world = mock(World.class);
    private final ActionRegistry registry = new ActionRegistry();
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        PlayerActionRegistrar.registerAll(registry, IMMEDIATE);
        when(player.getUniqueId()).thenReturn(id);
        when(player.getName()).thenReturn("Steve");
        when(player.getWorld()).thenReturn(world);
        when(player.getLocation()).thenReturn(new Location(world, 1, 2, 3, 90f, 15f));
        when(world.getName()).thenReturn("world");
        bukkit = Mockito.mockStatic(Bukkit.class);
        bukkit.when(() -> Bukkit.getPlayer(id)).thenReturn(player);
        bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    @Test
    void aDeadPlayerIsNotHealed() {
        // Bukkit would raise the health without bringing the player back:
        // they stay on the death screen with a living body.
        when(player.isDead()).thenReturn(true);

        assertEquals("players.action.dead", failureKey(run(PlayerActionIds.HEAL, new PlayerTargetInput(id))));
        assertEquals("players.action.dead", failureKey(run(PlayerActionIds.SET_HEALTH, new SetDoubleValueInput(id, 5.0))));
        verify(player, never()).setHealth(anyDouble());
    }

    @Test
    void aTeleportSetsPassengersDownFirstAndKeepsTheView() {
        when(player.teleportAsync(any(Location.class))).thenReturn(CompletableFuture.completedFuture(true));

        ActionResult<Void> result = teleport(TeleportInput.toCoordinates(id, "world", 100, 64, -30));

        assertInstanceOf(ActionResult.Success.class, result);
        ArgumentCaptor<Location> destination = ArgumentCaptor.forClass(Location.class);
        InOrder order = inOrder(player);
        order.verify(player).eject();
        order.verify(player).teleportAsync(destination.capture());
        assertEquals(90f, destination.getValue().getYaw());
        assertEquals(15f, destination.getValue().getPitch());
    }

    @Test
    void aTeleportThatFailsStillAnswers() {
        when(player.teleportAsync(any(Location.class))).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("chunk")));
        CompletableFuture<ActionResult<Void>> failed =
                new TeleportPlayerAction(IMMEDIATE).execute(CONTEXT, TeleportInput.toCoordinates(id, "world", 100, 64, -30));
        assertTrue(failed.isCompletedExceptionally());

        when(player.teleportAsync(any(Location.class))).thenThrow(new IllegalArgumentException("x not finite"));
        CompletableFuture<ActionResult<Void>> thrown =
                new TeleportPlayerAction(IMMEDIATE).execute(CONTEXT, TeleportInput.toCoordinates(id, "world", 100, 64, -30));
        assertTrue(thrown.isCompletedExceptionally());
    }

    @Test
    void aRefusedTeleportIsNoInternalError() {
        when(player.teleportAsync(any(Location.class))).thenReturn(CompletableFuture.completedFuture(false));

        assertEquals("players.action.teleport-refused", failureKey(teleport(TeleportInput.toCoordinates(id, "world", 100, 64, -30))));
    }

    @Test
    void clearingTheInventoryAlsoTakesTheCursorAndTheCraftingGrid() {
        PlayerInventory inventory = mock(PlayerInventory.class);
        when(inventory.getStorageContents()).thenReturn(new ItemStack[36]);
        when(player.getInventory()).thenReturn(inventory);
        when(player.getItemOnCursor()).thenReturn(new FakeItem(Material.DIAMOND, 3), (ItemStack) null);
        CraftingInventory grid = mock(CraftingInventory.class);
        ItemStack[][] matrixItems = {{new FakeItem(Material.STONE, 1), null, null, null}};
        when(grid.getMatrix()).thenAnswer(call -> matrixItems[0]);
        doAnswer(call -> matrixItems[0] = call.getArgument(0)).when(grid).setMatrix(any());
        InventoryView view = mock(InventoryView.class);
        when(view.getTopInventory()).thenReturn(grid);
        when(player.getOpenInventory()).thenReturn(view);

        ServiceRegistry services = new ServiceRegistry();
        List<String> backups = new ArrayList<>();
        services.register(InventoryBackups.class, (target, reason, by) -> {
            verify(player, never()).setItemOnCursor(null);
            assertEquals(1, matrixItems[0][0].getAmount(), "the backup comes before anything is gone");
            backups.add(reason + " by " + by);
        });

        ActionResult<InventoryChangeSummary> result =
                new ClearPlayerInventoryAction(IMMEDIATE, services).execute(CONTEXT, new PlayerTargetInput(id)).join();

        assertEquals(List.of("CLEAR by " + CONTEXT.actor().displayName()), backups);
        verify(player).setItemOnCursor(null);
        ActionResult.Success<InventoryChangeSummary> success = assertInstanceOf(ActionResult.Success.class, result);
        assertEquals(2, success.value().nonEmptyBefore());
        assertEquals(0, success.value().nonEmptyAfter());
    }

    private ActionResult<Void> teleport(TeleportInput input) {
        return new TeleportPlayerAction(IMMEDIATE).execute(CONTEXT, input).join();
    }

    private <I> ActionResult<Object> run(ActionId action, I input) {
        return registry.<I, Object>get(action).orElseThrow().action().execute(CONTEXT, input).join();
    }

    private static String failureKey(ActionResult<?> result) {
        return assertInstanceOf(ActionResult.Failure.class, result).messageKey().value();
    }
}
