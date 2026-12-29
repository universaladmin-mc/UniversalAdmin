package dev.universaladmin.gui;

import dev.universaladmin.localization.LocaleScope;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import java.util.logging.Level;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

/**
 * The single Bukkit listener for every UniversalAdmin GUI - registered once
 * in {@code UniversalAdminPlugin#bootstrapCore}, not per module or per page.
 * See the "Click Handling" section of docs/development/gui-framework.md for
 * the reasoning: one place decides "is this our inventory, and which
 * {@link GuiButton} was clicked", so no feature ever writes its own
 * {@code InventoryClickEvent} handler.
 *
 * <p>Recognizes a UniversalAdmin inventory via {@link GuiView} being its
 * {@link org.bukkit.inventory.InventoryHolder} - not by matching the
 * inventory title, which would silently break the moment a title is
 * localized differently per player.
 */
public final class GuiListener implements Listener {

    private final GuiSessionManager sessions;
    private final Plugin plugin;
    private final Function<Player, String> localeOf;

    public GuiListener(GuiSessionManager sessions, Plugin plugin) {
        this(sessions, plugin, player -> null);
    }

    /** @param localeOf the language a click is answered in - see {@code MessageService#localeOf} */
    public GuiListener(GuiSessionManager sessions, Plugin plugin, Function<Player, String> localeOf) {
        this.sessions = sessions;
        this.plugin = plugin;
        this.localeOf = localeOf;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        GuiView view = GuiView.of(event.getView().getTopInventory()).orElse(null);
        if (view == null) {
            return;
        }
        boolean clickedLockedSlot = event.getClickedInventory() != null
                && event.getClickedInventory().equals(event.getView().getTopInventory())
                && view.isLocked(event.getSlot());
        // Plain admin GUI by default: nothing can be taken out, dropped, or
        // shifted in from the player's own inventory - see GuiView#editable.
        // A registered GuiButton's slot (chrome, or a page's own locked
        // filler) and the frame stay protected even in an editable view:
        // editable() only ever promised freedom for the slots in between, see
        // its javadoc.
        boolean allowed = view.editable() && !clickedLockedSlot;
        if (!allowed) {
            event.setCancelled(true);
        } else {
            scheduleChange(view);
        }
        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(event.getView().getTopInventory())) {
            // Click landed in the player's own inventory (or nowhere) - already
            // handled by the cancel above; nothing of ours to dispatch to.
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getClick() == ClickType.DOUBLE_CLICK) {
            // Sent in addition to the two clicks it consists of - a button
            // would run a third time.
            return;
        }
        view.buttonAt(event.getSlot()).ifPresent(button -> {
            GuiSession session = sessions.sessionFor(player.getUniqueId());
            if (session.acceptButtonClick(System.nanoTime())) {
                LocaleScope.run(localeOf.apply(player), () -> button.handle(
                        new GuiClickContext(player, GuiClickType.from(event.getClick()), session, view)));
            }
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        GuiView view = GuiView.of(event.getView().getTopInventory()).orElse(null);
        if (view == null) {
            return;
        }
        int topSize = event.getView().getTopInventory().getSize();
        boolean touchesLockedSlot = event.getRawSlots().stream()
                .anyMatch(rawSlot -> rawSlot < topSize && view.isLocked(rawSlot));
        boolean allowed = view.editable() && !touchesLockedSlot;
        if (!allowed) {
            event.setCancelled(true);
        } else {
            scheduleChange(view);
        }
    }

    /**
     * Runs {@link GuiView#handleChange()} one tick after a click/drag this
     * listener let through - see that method's javadoc for why the delay is
     * necessary. Guards against the view having closed in the meantime
     * (e.g. the same tick's close already ran) by re-checking the top
     * inventory still holds this exact view.
     */
    private void scheduleChange(GuiView view) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            Player player = plugin.getServer().getPlayer(view.viewerId());
            if (player != null && view.isOpenFor(player)) {
                view.handleChange();
            }
        });
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        GuiView view = GuiView.of(event.getInventory()).orElse(null);
        if (view == null) {
            return;
        }
        view.handleClose();
        if (event.getReason() == InventoryCloseEvent.Reason.OPEN_NEW) {
            // Usually our own next page - the session (navigation history,
            // attributes) must survive that. If it was somebody else's
            // inventory instead, the menu is closed after all.
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                Player player = plugin.getServer().getPlayer(view.viewerId());
                if (player == null || GuiView.of(player.getOpenInventory().getTopInventory()).isEmpty()) {
                    view.leave();
                    sessions.remove(view.viewerId());
                }
            });
            return;
        }
        if (event.getReason() == InventoryCloseEvent.Reason.PLAYER) {
            view.leave();
        }
        sessions.remove(view.viewerId());
    }

    /**
     * Closes every open menu - when the plugin is disabled (a plugin manager,
     * {@code /reload}). Nothing cancels clicks from then on, so an open menu
     * would be a chest full of items to take. The server does not call a
     * disabled plugin's listeners any more, so {@link #onClose} is not enough.
     */
    public void closeAll(Collection<? extends Player> players) {
        for (Player player : List.copyOf(players)) {
            GuiView.of(player.getOpenInventory().getTopInventory()).ifPresent(view -> {
                try {
                    view.handleClose();
                } catch (RuntimeException e) {
                    plugin.getLogger().log(Level.WARNING, "Closing the menu " + view.pageId() + " failed", e);
                }
                player.closeInventory();
                sessions.remove(view.viewerId());
            });
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        // Defensive: DISCONNECT already triggers InventoryCloseEvent in the
        // normal case, but a session must never outlive the player either way.
        sessions.remove(event.getPlayer().getUniqueId());
    }
}
