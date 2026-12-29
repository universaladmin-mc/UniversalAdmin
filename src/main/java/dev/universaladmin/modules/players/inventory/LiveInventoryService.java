package dev.universaladmin.modules.players.inventory;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.players.action.InventoryEditRecord;
import dev.universaladmin.modules.players.action.PlayerActionIds;
import dev.universaladmin.permission.PermissionEvaluator;
import dev.universaladmin.permission.bukkit.PermissiblePermissionEvaluator;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Keeps every open inventory/ender chest editor live: once per tick each
 * editor's slots are merged with the player's real inventory (see {@link
 * SlotSync}), so the staff member sees the player's own moves immediately
 * and the player gets the staff member's edits immediately.
 *
 * <p>An editor ends when its view is no longer open (closed, or navigated
 * away from), the player leaves or the staff member loses the permission. Whatever the staff member changed during
 * the session is then recorded once, through {@link ActionExecutor} - one
 * audit entry per editing session ({@link PlayerActionIds#INVENTORY_EDIT} /
 * {@link PlayerActionIds#ENDERCHEST_EDIT}), not one per click.
 *
 * <p>Main thread only: {@link #tick()} runs from a repeating Bukkit task,
 * {@link #onQuit} from the server's quit event.
 */
public final class LiveInventoryService implements Listener {

    private final Map<UUID, LiveInventorySession> sessions = new HashMap<>();
    private final ActionExecutor actionExecutor;
    private final TaskScheduler scheduler;
    private final MessageService messages;

    public LiveInventoryService(ActionExecutor actionExecutor, TaskScheduler scheduler, MessageService messages) {
        this.actionExecutor = actionExecutor;
        this.scheduler = scheduler;
        this.messages = messages;
    }

    /**
     * Starts keeping {@code slots} of {@code view} equal to {@code target}'s
     * inventory/ender chest, filling them with its current contents right
     * away. An earlier editor of the same viewer ends first.
     */
    public void start(GuiView view, Player viewer, Player target, LiveInventoryKind kind, boolean editable, List<LiveInventorySlot> slots) {
        LiveInventorySession previous = sessions.remove(viewer.getUniqueId());
        if (previous != null) {
            syncOnceMore(previous, viewer, Bukkit.getPlayer(previous.targetId()));
            finish(previous, viewer);
        }
        sessions.put(viewer.getUniqueId(), new LiveInventorySession(view, viewer.getUniqueId(), target, kind, editable, slots));
    }

    /** One sync pass over every open editor - called every tick. */
    public void tick() {
        if (sessions.isEmpty()) {
            return;
        }
        // Over a copy: ending an editor closes an inventory, which fires
        // events that may start or end other editors.
        for (LiveInventorySession session : List.copyOf(sessions.values())) {
            Player viewer = Bukkit.getPlayer(session.viewerId());
            Player target = Bukkit.getPlayer(session.targetId());
            String lost = viewer == null ? null : lostPermission(session, viewer);
            if (viewer != null && target != null && lost == null && session.view().isOpenFor(viewer)) {
                session.sync(target, viewer);
                continue;
            }
            if (sessions.remove(session.viewerId(), session)) {
                end(session, viewer, target, target == null ? "players.gui.inventory.target-left" : lost);
            }
        }
    }

    /**
     * Ends the editors of a player who leaves, and those others have open on
     * them, while both inventories can still be written: the server saves the
     * leaving player's inventory right after this event, so the staff
     * member's last change has to be in it by then. Runs before other plugins'
     * quit handlers, which may save or swap the inventory themselves.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        for (LiveInventorySession session : List.copyOf(sessions.values())) {
            boolean viewerLeft = session.viewerId().equals(player.getUniqueId());
            boolean targetLeft = session.targetId().equals(player.getUniqueId());
            if ((viewerLeft || targetLeft) && sessions.remove(session.viewerId(), session)) {
                end(session, viewerLeft ? player : Bukkit.getPlayer(session.viewerId()),
                        targetLeft ? player : Bukkit.getPlayer(session.targetId()),
                        targetLeft && !viewerLeft ? "players.gui.inventory.target-left" : null);
            }
        }
    }

    /** Ends every editor - on module disable. */
    public void closeAll() {
        List<LiveInventorySession> open = List.copyOf(sessions.values());
        sessions.clear();
        for (LiveInventorySession session : open) {
            end(session, Bukkit.getPlayer(session.viewerId()), Bukkit.getPlayer(session.targetId()), null);
        }
    }

    /** What to say to somebody whose permission was taken away while the editor is open; {@code null} while they have it. */
    private static String lostPermission(LiveInventorySession session, Player viewer) {
        if (!session.kind().mayView(viewer)) {
            return "gui.not-allowed";
        }
        return session.editable() && !session.kind().mayEdit(viewer) ? "error.no-permission" : null;
    }

    /** @param why the text that says why it ended, {@code null} for none */
    private void end(LiveInventorySession session, Player viewer, Player target, String why) {
        syncOnceMore(session, viewer, target);
        if (viewer != null && session.view().isOpenFor(viewer)) {
            viewer.closeInventory();
            if (why != null) {
                viewer.sendMessage(ComponentMessages.render(messages.get(viewer, MessageKey.of("command.prefix"))
                        + messages.get(viewer, MessageKey.of(why), PlayerNames.shownTo(viewer, session.targetId(), session.targetName()))));
            }
        }
        finish(session, viewer);
    }

    /**
     * A click in the same tick as the end is already in the view's inventory.
     * Not for a view-only editor: it has nothing to hand over, and its window
     * may already show the next page - writing the player's items into that
     * would paint over the menu.
     */
    private static void syncOnceMore(LiveInventorySession session, Player viewer, Player target) {
        if (session.editable() && viewer != null && target != null) {
            session.sync(target, viewer);
        }
    }

    /** Records the session's changes (if any) and tells the staff member what changed. */
    private void finish(LiveInventorySession session, Player viewer) {
        if (!session.editable() || !session.changedAnything()) {
            return;
        }
        ActionId id = session.kind() == LiveInventoryKind.INVENTORY ? PlayerActionIds.INVENTORY_EDIT : PlayerActionIds.ENDERCHEST_EDIT;
        InventoryEditRecord record = new InventoryEditRecord(session.targetId(), session.targetName(), session.summary());
        actionExecutor.execute(id, contextFor(session, viewer), record).whenComplete((result, error) -> scheduler.runOnMainThread(() -> {
            Player online = Bukkit.getPlayer(session.viewerId());
            if (online != null && error == null) {
                GuiActions.report(online, messages, result, MessageKey.of("players.gui.action.success"));
            }
        }));
    }

    /**
     * The staff member as actor. If they already left, or just lost the
     * permission, what they changed before is recorded all the same - the
     * session was opened as editable, which is exactly the permission the
     * record needs.
     */
    private static ActionContext contextFor(LiveInventorySession session, Player viewer) {
        PermissionEvaluator permissions = viewer != null && viewer.isOnline() && lostPermission(session, viewer) == null
                ? new PermissiblePermissionEvaluator(viewer)
                : node -> session.editable();
        String name = viewer != null ? PlayerNames.real(viewer) : Bukkit.getOfflinePlayer(session.viewerId()).getName();
        return new ActionContext(Actor.player(session.viewerId(), name == null ? session.viewerId().toString() : name, permissions), Source.GUI);
    }
}
