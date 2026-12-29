package dev.universaladmin.modules.players.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.backup.InventoryBackups;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * The dangerous "Clear Inventory" action - clears main storage, armor,
 * offhand, the item on the cursor and the 2x2 crafting grid (matching vanilla
 * {@code /clear} semantics), never the ender chest. The GUI gates this behind {@code ConfirmationDialog} before ever
 * calling it; this class has no confirmation concept of its own (that's a
 * GUI-layer concern, see docs/development/gui-framework.md).
 */
public final class ClearPlayerInventoryAction implements Action<PlayerTargetInput, InventoryChangeSummary> {

    public static final ActionId ID = PlayerActionIds.INVENTORY_CLEAR;

    private final TaskScheduler scheduler;
    private final ServiceRegistry services;

    public ClearPlayerInventoryAction(TaskScheduler scheduler, ServiceRegistry services) {
        this.scheduler = scheduler;
        this.services = services;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<InventoryChangeSummary>> execute(ActionContext context, PlayerTargetInput input) {
        CompletableFuture<ActionResult<InventoryChangeSummary>> future = new CompletableFuture<>();
        scheduler.runOnMainThread(() -> {
            Player player = Bukkit.getPlayer(input.targetId());
            if (player == null || context.hides(input.targetId())) {
                future.complete(ActionResult.failure(
                        ActionResult.FailureReason.NOT_FOUND, MessageKey.of("players.action.offline")));
                return;
            }
            PlayerInventory inventory = player.getInventory();
            services.get(InventoryBackups.class).ifPresent(backups ->
                    backups.beforeChange(player, InventoryBackups.Reason.CLEAR, context.actor().displayName()));
            ItemStack[] before = fullContents(player);
            inventory.setStorageContents(new ItemStack[inventory.getStorageContents().length]);
            inventory.setHelmet(null);
            inventory.setChestplate(null);
            inventory.setLeggings(null);
            inventory.setBoots(null);
            inventory.setItemInOffHand(null);
            // What the player is moving around right now would otherwise
            // survive: it goes back into the inventory when they close it.
            player.setItemOnCursor(null);
            craftingGrid(player).ifPresent(grid -> grid.setMatrix(new ItemStack[grid.getMatrix().length]));
            InventoryChangeSummary summary = InventoryChangeSummary.of(before, fullContents(player));
            future.complete(ActionResult.success(summary, MessageKey.of("players.result.inventory-cleared"),
                    player.getName(), Integer.toString(summary.nonEmptyBefore())));
        });
        return future;
    }

    /** The 2x2 grid of the player's own inventory screen - not a crafting table's 3x3, a chest or any other open inventory. */
    private static Optional<CraftingInventory> craftingGrid(Player player) {
        return player.getOpenInventory().getTopInventory() instanceof CraftingInventory grid && grid.getMatrix().length == 4
                ? Optional.of(grid)
                : Optional.empty();
    }

    private static ItemStack[] fullContents(Player player) {
        PlayerInventory inventory = player.getInventory();
        List<ItemStack> all = new ArrayList<>(Arrays.asList(inventory.getStorageContents()));
        all.add(inventory.getHelmet());
        all.add(inventory.getChestplate());
        all.add(inventory.getLeggings());
        all.add(inventory.getBoots());
        all.add(inventory.getItemInOffHand());
        all.add(player.getItemOnCursor());
        craftingGrid(player).ifPresent(grid -> all.addAll(Arrays.asList(grid.getMatrix())));
        return all.toArray(new ItemStack[0]);
    }
}
