package dev.universaladmin.modules.moderation;

import com.destroystokyo.paper.event.player.PlayerPickupExperienceEvent;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.SelectionDialog;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.moderation.action.FreezeInput;
import dev.universaladmin.modules.moderation.action.ModerationActionIds;
import dev.universaladmin.modules.moderation.action.UnfreezeInput;
import dev.universaladmin.modules.moderation.gui.ModerationGuiContext;
import dev.universaladmin.modules.moderation.gui.ModeratePlayerPage;
import dev.universaladmin.modules.moderation.gui.PunishmentListPage;
import dev.universaladmin.modules.players.PlayerPermissions;
import dev.universaladmin.modules.players.action.PlayerActionIds;
import dev.universaladmin.modules.players.action.TeleportInput;
import dev.universaladmin.modules.players.action.TeleportKind;
import dev.universaladmin.modules.players.gui.PlayersGui;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.settings.SettingsService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerPickupArrowEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Dispatches held Staff Mode tools and blocks the unconditional Staff Mode
 * protections (item pickup, block breaking - damage is {@code
 * Entity#setInvulnerable}, no listener needed, see {@code
 * StaffModeService#applyEntry}). Every tool-item branch cancels the
 * triggering event <b>before</b> dispatching, regardless of what was
 * clicked - "a tool interaction must never accidentally trigger a normal
 * world action" applies even when a Player-Inspector-holding staff member
 * right-clicks a cow, not just when they right-click another player.
 */
public final class StaffModeGuardListener implements Listener {

    private static final long TOOL_REUSE_NANOS = 250_000_000L;

    private final StaffModeState staffModeState;
    private final StaffToolItems toolItems;
    private final FreezeRuntimeState freezeState;
    private final ActionExecutor actionExecutor;
    private final ModerationGuiContext guiContext;
    private final SettingsService settings;
    private final ServiceRegistry services;
    /**
     * One physical right-click on a player can arrive as both an entity
     * interaction and an "interact with air" - without this, a toggle tool
     * (Freeze) would run twice and undo itself.
     */
    private final Map<UUID, Long> lastToolUse = new HashMap<>();

    public StaffModeGuardListener(
            StaffModeState staffModeState, StaffToolItems toolItems, FreezeRuntimeState freezeState,
            ActionExecutor actionExecutor, ModerationGuiContext guiContext, SettingsService settings, ServiceRegistry services) {
        this.staffModeState = staffModeState;
        this.toolItems = toolItems;
        this.freezeState = freezeState;
        this.actionExecutor = actionExecutor;
        this.guiContext = guiContext;
        this.settings = settings;
        this.services = services;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (!staffModeState.isActive(player.getUniqueId())) {
            return;
        }
        if (event.getHand() == EquipmentSlot.OFF_HAND) {
            // The second half of a click with a tool - the main hand has been handled.
            event.setCancelled(true);
            return;
        }
        toolItems.toolOf(event.getItem()).ifPresent(tool -> {
            event.setCancelled(true);
            if (lockedByFreeze(player)) {
                return;
            }
            inLanguageOf(player, () -> {
                switch (tool) {
                    case TELEPORT_PICKER -> openTeleportPicker(player);
                    case VANISH_TOGGLE -> run(player, ModerationActionIds.VANISH, null);
                    case EXIT_STAFF_MODE -> run(player, ModerationActionIds.STAFF_MODE_EXIT, null);
                    default -> {
                        // PLAYER_INSPECTOR/FREEZE_TOOL/INVENTORY_INSPECTOR/
                        // ENDERCHEST_INSPECTOR/MODERATE_TOOL/TELEPORT_TOOL act on
                        // the player in the crosshair, at any distance up to the
                        // configured range - not only on one close enough to
                        // right-click directly (that case is onInteractEntity).
                        if (event.getAction().isRightClick()) {
                            Player target = StaffModeTargeting.targetedPlayer(
                                    player, settings.get(ModerationSettings.STAFFMODE_TARGET_RANGE_BLOCKS));
                            if (target == null) {
                                player.sendActionBar(text("moderation.gui.staffmode.actionbar.no-target"));
                            } else {
                                useOn(player, tool, target);
                            }
                        }
                    }
                }
            });
        });
    }

    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        if (!staffModeState.isActive(player.getUniqueId())) {
            return;
        }
        toolItems.toolOf(player.getInventory().getItemInMainHand()).ifPresent(tool -> {
            event.setCancelled(true);
            // Bukkit fires this event once per hand the client reports for a
            // single physical right-click; without this guard, every tool below
            // (Freeze in particular) runs twice per click. Only the main hand
            // ever holds a tool item, so the off-hand firing is always a no-op
            // duplicate here.
            if (event.getHand() == EquipmentSlot.HAND && event.getRightClicked() instanceof Player target && !lockedByFreeze(player)) {
                inLanguageOf(player, () -> useOn(player, tool, target));
            }
        });
    }

    /** Events of their own for {@code onInteractEntity}'s subclasses - otherwise a tool could be put on an armor stand. */
    @EventHandler
    public void onInteractAtEntity(PlayerInteractAtEntityEvent event) {
        cancelInStaffMode(event.getPlayer(), event);
    }

    @EventHandler
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        cancelInStaffMode(event.getPlayer(), event);
    }

    /** A frozen staff member keeps the tools, but cannot use them to get out of it. */
    private boolean lockedByFreeze(Player player) {
        return freezeState.isFrozen(player.getUniqueId()) && settings.get(ModerationSettings.FREEZE_BLOCK_INTERACTION);
    }

    /** Runs {@code task} with texts in {@code player}'s language - an event has none of its own. */
    private void inLanguageOf(Player player, Runnable task) {
        LocaleScope.run(guiContext.messages().localeOf(player), task);
    }

    /** Runs a player-targeting tool on {@code target} - at most once per physical click, see {@link #lastToolUse}. */
    private void useOn(Player staff, StaffToolItems.Tool tool, Player target) {
        long now = System.nanoTime();
        Long previous = lastToolUse.get(staff.getUniqueId());
        if (previous != null && now - previous < TOOL_REUSE_NANOS) {
            return;
        }
        lastToolUse.put(staff.getUniqueId(), now);
        PlayerRef ref = new PlayerRef(target.getUniqueId(), PlayerNames.real(target));
        switch (tool) {
            case PLAYER_INSPECTOR -> open(staff, ModerationPermissions.VIEW,
                    () -> PunishmentListPage.forTarget(guiContext, target.getUniqueId()).open(staff));
            case INVENTORY_INSPECTOR -> open(staff, PlayerPermissions.INVENTORY_VIEW,
                    () -> playersGui(staff).ifPresent(gui -> gui.openInventory(staff, ref)));
            case ENDERCHEST_INSPECTOR -> open(staff, PlayerPermissions.ENDERCHEST_VIEW,
                    () -> playersGui(staff).ifPresent(gui -> gui.openEnderChest(staff, ref)));
            case FREEZE_TOOL -> toggleFreeze(staff, target);
            case MODERATE_TOOL -> open(staff, ModerationPermissions.USE,
                    () -> new ModeratePlayerPage(guiContext, target.getUniqueId(), PlayerNames.real(target)).open(staff));
            case TELEPORT_TOOL -> run(staff, PlayerActionIds.TELEPORT,
                    TeleportInput.of(TeleportKind.ADMIN_TO_PLAYER, target.getUniqueId()));
            default -> {
                // TELEPORT_PICKER/VANISH_TOGGLE/EXIT_STAFF_MODE don't need a target - handled in onInteract.
            }
        }
    }

    /** Opens a page for staff who may open it from the menu, too - a tool is a shortcut, not a permission. */
    private void open(Player staff, PermissionNode permission, Runnable page) {
        if (staff.hasPermission(permission.value())) {
            page.run();
        } else {
            staff.sendMessage(text("error.no-permission"));
        }
    }

    /** The Players module's live inventory editors - absent while that module is disabled. */
    private Optional<PlayersGui> playersGui(Player staff) {
        Optional<PlayersGui> gui = services.get(PlayersGui.class);
        if (gui.isEmpty()) {
            staff.sendMessage(text("command.error.disabled"));
        }
        return gui;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastToolUse.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player) {
            cancelInStaffMode(player, event);
        }
    }

    /** Arrows and tridents are no items while they stick in the ground - an event of their own. */
    @EventHandler
    public void onPickupArrow(PlayerPickupArrowEvent event) {
        cancelInStaffMode(event.getPlayer(), event);
    }

    /** Experience collected now would be gone with the snapshot. */
    @EventHandler
    public void onPickupExperience(PlayerPickupExperienceEvent event) {
        cancelInStaffMode(event.getPlayer(), event);
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        cancelInStaffMode(event.getPlayer(), event);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        cancelInStaffMode(event.getPlayer(), event);
    }

    @EventHandler
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        cancelInStaffMode(event.getPlayer(), event);
    }

    private void cancelInStaffMode(Player player, Cancellable event) {
        if (staffModeState.isActive(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    /**
     * {@code /kill} and the void reach an invulnerable player, too: the
     * tools stay instead of dropping, and so do level and experience - they
     * are in the snapshot already and would exist twice. First of all, so
     * that a grave plugin finds nothing to keep.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent event) {
        if (staffModeState.isActive(event.getEntity().getUniqueId())) {
            event.getDrops().clear();
            event.setKeepInventory(true);
            event.setKeepLevel(true);
            event.setDroppedExp(0);
        }
    }

    /**
     * Locks the entire hotbar/inventory while in Staff Mode - it's nothing
     * but the tool kit and otherwise empty (see {@code StaffModeService#applyEntry}),
     * so there is never a legitimate reason to move, swap, or shift-click
     * anything in it. Does not touch a click/drag inside one of
     * UniversalAdmin's own {@link GuiView}-backed pages (Player Inspector,
     * Inventory Inspector, Moderate) - {@code GuiListener} already owns
     * those entirely.
     */
    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !staffModeState.isActive(player.getUniqueId())) {
            return;
        }
        if (GuiView.of(event.getView().getTopInventory()).isPresent()) {
            return;
        }
        event.setCancelled(true);
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !staffModeState.isActive(player.getUniqueId())) {
            return;
        }
        if (GuiView.of(event.getView().getTopInventory()).isPresent()) {
            return;
        }
        event.setCancelled(true);
    }

    /** Opens a picker over every other online player the staff member may see, then {@link #openTeleportActionChoice} for the one chosen. */
    private void openTeleportPicker(Player staff) {
        List<Player> candidates = Bukkit.getOnlinePlayers().stream()
                .filter(p -> !p.getUniqueId().equals(staff.getUniqueId()) && staff.canSee(p))
                .<Player>map(p -> p)
                .toList();
        SelectionDialog.open(staff, guiContext.framework(), guiContext.messages(), guiContext.scheduler(),
                text("moderation.gui.staffmode.teleport-picker.select-player"),
                candidates,
                p -> GuiItem.playerHead(p, Component.text(p.getName()), List.of()),
                (clickCtx, target) -> openTeleportActionChoice(clickCtx.viewer(), target));
    }

    /** Opens the "teleport to them" vs. "bring them" choice for {@code target}, then runs {@code PlayerActionIds#TELEPORT}. */
    private void openTeleportActionChoice(Player staff, Player target) {
        SelectionDialog.open(staff, guiContext.framework(), guiContext.messages(), guiContext.scheduler(),
                text("moderation.gui.staffmode.teleport-picker.select-action", target.getName()),
                List.of(TeleportChoice.TO_TARGET, TeleportChoice.BRING_TARGET),
                choice -> GuiItem.of(choice.material, text(choice.labelKey)),
                (clickCtx, choice) -> run(staff, PlayerActionIds.TELEPORT, TeleportInput.of(choice.kind, target.getUniqueId())));
    }

    private enum TeleportChoice {
        TO_TARGET(TeleportKind.ADMIN_TO_PLAYER, Material.ENDER_PEARL, "moderation.gui.staffmode.teleport-picker.to-target"),
        BRING_TARGET(TeleportKind.BRING_TO_ADMIN, Material.LEAD, "moderation.gui.staffmode.teleport-picker.bring-target");

        private final TeleportKind kind;
        private final Material material;
        private final String labelKey;

        TeleportChoice(TeleportKind kind, Material material, String labelKey) {
            this.kind = kind;
            this.material = material;
            this.labelKey = labelKey;
        }
    }

    private void toggleFreeze(Player player, Player target) {
        if (freezeState.isFrozen(target.getUniqueId())) {
            run(player, ModerationActionIds.UNFREEZE, new UnfreezeInput(target.getUniqueId()));
        } else {
            // Kept with the punishment and shown to the player: the server's language, like every stored reason.
            String reason = LocaleScope.call(null, () -> guiContext.messages().get(MessageKey.of("moderation.gui.staffmode.tool.freeze-reason")));
            run(player, ModerationActionIds.FREEZE, new FreezeInput(target.getUniqueId(), reason));
        }
    }

    /** Runs an action and tells the staff member what came of it - a tool that is refused must not look broken. */
    private <I> void run(Player staff, ActionId id, I input) {
        GuiActions.runAndReport(actionExecutor, guiContext.scheduler(), guiContext.messages(), staff, id, input, null, () -> { });
    }

    private Component text(String key, Object... args) {
        return ComponentMessages.render(guiContext.messages().get(MessageKey.of(key), args));
    }
}
