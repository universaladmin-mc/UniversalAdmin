package dev.universaladmin.modules.moderation;

import dev.universaladmin.gui.GuiView;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingsService;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryInteractEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/**
 * Enforces a FREEZE punishment's configurable blocks - each check reads
 * only {@link FreezeRuntimeState} (in-memory), never {@code
 * PunishmentService}, since {@link PlayerMoveEvent} fires every tick a
 * player moves. {@link PlayerTeleportEvent} needs its own handler despite
 * extending {@code PlayerMoveEvent} - same "subclass has its own {@code
 * HandlerList}" Bukkit dispatch quirk as {@code EntityTargetLivingEntityEvent}
 * (see {@link VanishEnforcementListener}).
 */
public final class FreezeGuardListener implements Listener {

    private final FreezeRuntimeState freezeState;
    private final SettingsService settings;

    public FreezeGuardListener(FreezeRuntimeState freezeState, SettingsService settings) {
        this.freezeState = freezeState;
        this.settings = settings;
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        if (event.hasChangedPosition()) {
            block(event.getPlayer(), ModerationSettings.FREEZE_BLOCK_MOVEMENT, event);
        }
    }

    /** Who rides is moved by the vehicle, without a move event - so nobody frozen gets on one, also not back on it after a rejoin. */
    @EventHandler
    public void onMount(EntityMountEvent event) {
        if (event.getEntity() instanceof Player player) {
            block(player, ModerationSettings.FREEZE_BLOCK_MOVEMENT, event);
        }
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent event) {
        block(event.getPlayer(), ModerationSettings.FREEZE_BLOCK_TELEPORT, event);
    }

    @EventHandler
    public void onPortal(PlayerPortalEvent event) {
        block(event.getPlayer(), ModerationSettings.FREEZE_BLOCK_TELEPORT, event);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        block(event.getPlayer(), ModerationSettings.FREEZE_BLOCK_INTERACTION, event);
    }

    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        block(event.getPlayer(), ModerationSettings.FREEZE_BLOCK_INTERACTION, event);
    }

    @EventHandler
    public void onInteractAtEntity(PlayerInteractAtEntityEvent event) {
        block(event.getPlayer(), ModerationSettings.FREEZE_BLOCK_INTERACTION, event);
    }

    @EventHandler
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        block(event.getPlayer(), ModerationSettings.FREEZE_BLOCK_INTERACTION, event);
    }

    @EventHandler
    public void onAttack(PrePlayerAttackEntityEvent event) {
        block(event.getPlayer(), ModerationSettings.FREEZE_BLOCK_INTERACTION, event);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        blockInventory(event);
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        blockInventory(event);
    }

    /** Dropping (Q) and swapping hands (F) work without opening the inventory. */
    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        block(event.getPlayer(), ModerationSettings.FREEZE_BLOCK_INVENTORY, event);
    }

    @EventHandler
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        block(event.getPlayer(), ModerationSettings.FREEZE_BLOCK_INVENTORY, event);
    }

    @EventHandler
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!CommandNames.matches(settings.get(ModerationSettings.FREEZE_ALLOWED_COMMANDS), event.getMessage())) {
            block(event.getPlayer(), ModerationSettings.FREEZE_BLOCK_COMMANDS, event);
        }
    }

    private void blockInventory(InventoryInteractEvent event) {
        // A frozen player who is also staff shouldn't be locked out of the
        // UniversalAdmin GUI itself - only vanilla inventories are blocked.
        if (event.getWhoClicked() instanceof Player player && GuiView.of(event.getView().getTopInventory()).isEmpty()) {
            block(player, ModerationSettings.FREEZE_BLOCK_INVENTORY, event);
        }
    }

    private void block(Player player, SettingKey<Boolean> setting, Cancellable event) {
        if (freezeState.isFrozen(player.getUniqueId()) && settings.get(setting)) {
            event.setCancelled(true);
        }
    }
}
