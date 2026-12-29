package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.Test;

/**
 * {@link GuiListener} is the single click/close/quit handler for every
 * UniversalAdmin GUI - see docs/development/gui-framework.md's "Click
 * Handling" and "Player Session" sections. Every Bukkit event type here is
 * mocked directly rather than driven through a real inventory/server (this
 * project doesn't run a Paper-server-mocking framework, see
 * docs/development/testing.md) - each test wires up only the handful of
 * event accessors {@link GuiListener} actually calls.
 */
class GuiListenerTest {

    private final GuiSessionManager sessions = new GuiSessionManager();
    private final Plugin plugin = mockPlugin();
    private final GuiListener listener = new GuiListener(sessions, plugin);

    /** Just enough of the {@code Plugin -> Server -> BukkitScheduler} chain for {@code GuiListener#scheduleChange} not to NPE. */
    private static Plugin mockPlugin() {
        Plugin plugin = mock(Plugin.class);
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        return plugin;
    }

    @Test
    void onCloseRemovesTheSessionForAGenuineClose() {
        UUID playerId = UUID.randomUUID();
        sessions.sessionFor(playerId);
        InventoryCloseEvent event = closeEventFor(playerId, InventoryCloseEvent.Reason.PLAYER);

        listener.onClose(event);

        assertFalse(sessions.hasSession(playerId));
        verify(GuiView.of(event.getInventory()).orElseThrow()).leave();
    }

    /** "Teleport to Spawn" - its page comes back afterwards. */
    @Test
    void aMenuATeleportClosesWasNotLeft() {
        InventoryCloseEvent event = closeEventFor(UUID.randomUUID(), InventoryCloseEvent.Reason.TELEPORT);

        listener.onClose(event);

        verify(GuiView.of(event.getInventory()).orElseThrow(), never()).leave();
    }

    @Test
    void onCloseKeepsTheSessionWhenNavigatingToAnotherPage() {
        UUID playerId = UUID.randomUUID();
        sessions.sessionFor(playerId);
        InventoryCloseEvent event = closeEventFor(playerId, InventoryCloseEvent.Reason.OPEN_NEW);

        listener.onClose(event);

        assertTrue(sessions.hasSession(playerId), "OPEN_NEW is us navigating, not the player leaving the GUI system");
    }

    /** The API's promise for {@link GuiView#onClose}: an editor that saves on close must not lose its items to "back". */
    @Test
    void onCloseRunsTheCloseCallbackAlsoWhenAnotherPageOpens() {
        InventoryCloseEvent event = closeEventFor(UUID.randomUUID(), InventoryCloseEvent.Reason.OPEN_NEW);
        GuiView view = GuiView.of(event.getInventory()).orElseThrow();

        listener.onClose(event);

        verify(view).handleClose();
    }

    @Test
    void aForeignInventoryOpenedOverAMenuEndsItsSession() {
        UUID playerId = UUID.randomUUID();
        sessions.sessionFor(playerId);
        Player player = playerWithOpen(null);
        when(plugin.getServer().getPlayer(playerId)).thenReturn(player);

        listener.onClose(closeEventFor(playerId, InventoryCloseEvent.Reason.OPEN_NEW));
        runNextTick();

        assertFalse(sessions.hasSession(playerId), "its history would show up in the next menu as a stale back button");
    }

    @Test
    void theNextPageKeepsTheSession() {
        UUID playerId = UUID.randomUUID();
        sessions.sessionFor(playerId);
        Player player = playerWithOpen(windowShowing(mock(GuiView.class)));
        when(plugin.getServer().getPlayer(playerId)).thenReturn(player);

        listener.onClose(closeEventFor(playerId, InventoryCloseEvent.Reason.OPEN_NEW));
        runNextTick();

        assertTrue(sessions.hasSession(playerId));
    }

    @Test
    void closeAllSavesAndClosesOurMenusOnly() {
        UUID playerId = UUID.randomUUID();
        sessions.sessionFor(playerId);
        GuiView view = mock(GuiView.class);
        when(view.viewerId()).thenReturn(playerId);
        Player inMenu = playerWithOpen(windowShowing(view));
        Player inChest = playerWithOpen(null);

        listener.closeAll(java.util.List.of(inMenu, inChest));

        verify(view).handleClose();
        verify(inMenu).closeInventory();
        verify(inChest, never()).closeInventory();
        assertFalse(sessions.hasSession(playerId));
    }

    private void runNextTick() {
        org.mockito.ArgumentCaptor<Runnable> task = org.mockito.ArgumentCaptor.forClass(Runnable.class);
        verify(plugin.getServer().getScheduler()).runTask(org.mockito.ArgumentMatchers.eq(plugin), task.capture());
        task.getValue().run();
    }

    private static Player playerWithOpen(org.bukkit.inventory.InventoryHolder holder) {
        Inventory top = mock(Inventory.class);
        doReturn(holder).when(top).getHolder();
        InventoryView open = mock(InventoryView.class);
        when(open.getTopInventory()).thenReturn(top);
        Player player = mock(Player.class);
        when(player.getOpenInventory()).thenReturn(open);
        return player;
    }

    @Test
    void onCloseIgnoresAnInventoryThatIsNotOurs() {
        InventoryCloseEvent event = mock(InventoryCloseEvent.class);
        Inventory inventory = mock(Inventory.class);
        when(inventory.getHolder()).thenReturn(null);
        when(event.getInventory()).thenReturn(inventory);

        listener.onClose(event); // must not throw, must not touch sessions

        assertEquals(0, sessions.activeSessionCount());
    }

    @Test
    void onQuitRemovesTheSessionAsADefensiveSecondCleanupPath() {
        UUID playerId = UUID.randomUUID();
        sessions.sessionFor(playerId);
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(playerId);
        PlayerQuitEvent event = mock(PlayerQuitEvent.class);
        when(event.getPlayer()).thenReturn(player);

        listener.onQuit(event);

        assertFalse(sessions.hasSession(playerId));
    }

    @Test
    void onClickCancelsAndDispatchesToTheButtonAtTheClickedSlot() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        GuiView view = mock(GuiView.class);
        when(view.editable()).thenReturn(false);
        GuiButton.ClickHandler handler = mock(GuiButton.ClickHandler.class);
        GuiButton button = GuiButton.of(null, handler);
        when(view.buttonAt(4)).thenReturn(java.util.Optional.of(button));
        when(view.isLocked(4)).thenReturn(true);

        Inventory topInventory = mock(Inventory.class);
        doReturn(windowShowing(view)).when(topInventory).getHolder();
        InventoryView invView = mock(InventoryView.class);
        when(invView.getTopInventory()).thenReturn(topInventory);

        InventoryClickEvent event = mock(InventoryClickEvent.class);
        when(event.getView()).thenReturn(invView);
        when(event.getClickedInventory()).thenReturn(topInventory);
        when(event.getSlot()).thenReturn(4);
        when(event.getClick()).thenReturn(org.bukkit.event.inventory.ClickType.LEFT);
        when(event.getWhoClicked()).thenReturn(player);

        listener.onClick(event);

        verify(event).setCancelled(true);
        verify(handler).handle(org.mockito.ArgumentMatchers.any());
    }

    /**
     * What a client sends for a double click: LEFT, LEFT, DOUBLE_CLICK. The
     * button redraws the page every time, so each event meets a new view.
     */
    @Test
    void aDoubleClickRunsAButtonOnceEvenIfTheFirstClickRedrewThePage() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        GuiButton.ClickHandler handler = mock(GuiButton.ClickHandler.class);

        for (var click : java.util.List.of(org.bukkit.event.inventory.ClickType.LEFT,
                org.bukkit.event.inventory.ClickType.LEFT, org.bukkit.event.inventory.ClickType.DOUBLE_CLICK)) {
            listener.onClick(clickOn(player, handler, click));
        }

        verify(handler).handle(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void theDoubleClickEventItselfNeverReachesAButton() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        GuiButton.ClickHandler handler = mock(GuiButton.ClickHandler.class);
        InventoryClickEvent event = clickOn(player, handler, org.bukkit.event.inventory.ClickType.DOUBLE_CLICK);

        listener.onClick(event);

        verify(event).setCancelled(true);
        verify(handler, never()).handle(org.mockito.ArgumentMatchers.any());
    }

    private static InventoryClickEvent clickOn(Player player, GuiButton.ClickHandler handler, org.bukkit.event.inventory.ClickType click) {
        GuiView view = mock(GuiView.class);
        when(view.buttonAt(4)).thenReturn(java.util.Optional.of(GuiButton.of(null, handler)));
        when(view.isLocked(4)).thenReturn(true);
        Inventory topInventory = mock(Inventory.class);
        doReturn(windowShowing(view)).when(topInventory).getHolder();
        InventoryView invView = mock(InventoryView.class);
        when(invView.getTopInventory()).thenReturn(topInventory);
        InventoryClickEvent event = mock(InventoryClickEvent.class);
        when(event.getView()).thenReturn(invView);
        when(event.getClickedInventory()).thenReturn(topInventory);
        when(event.getSlot()).thenReturn(4);
        when(event.getClick()).thenReturn(click);
        when(event.getWhoClicked()).thenReturn(player);
        return event;
    }

    /**
     * The header row is drawn before a page says it is editable: without the
     * lock, staff could take its panes and icon out of an inventory editor -
     * or put an item there and lose it.
     */
    @Test
    void theFrameOfAnEditableViewIsLocked() {
        GuiWindow window = mock(GuiWindow.class);
        Inventory inventory = mock(Inventory.class);
        when(window.getInventory()).thenReturn(inventory);
        GuiView view = new GuiView(mock(GuiPage.class), window, GuiObjections.none());
        when(window.current()).thenReturn(view);

        view.placeFrame(0, mock(GuiItem.class));
        view.place(9, mock(GuiItem.class));
        view.editable(true);

        assertTrue(view.isLocked(0));
        assertFalse(view.isLocked(9), "a mirrored item stays movable");
        view.clear(0);
        assertFalse(view.isLocked(0));
    }

    @Test
    void onClickDoesNotCancelAnEditableView() {
        GuiView view = mock(GuiView.class);
        when(view.editable()).thenReturn(true);

        Inventory topInventory = mock(Inventory.class);
        doReturn(windowShowing(view)).when(topInventory).getHolder();
        InventoryView invView = mock(InventoryView.class);
        when(invView.getTopInventory()).thenReturn(topInventory);

        InventoryClickEvent event = mock(InventoryClickEvent.class);
        when(event.getView()).thenReturn(invView);
        when(event.getClickedInventory()).thenReturn(null);

        listener.onClick(event);

        verify(event, never()).setCancelled(anyBoolean());
    }

    @Test
    void onDragCancelsADragIntoANonEditableView() {
        GuiView view = mock(GuiView.class);
        when(view.editable()).thenReturn(false);
        Inventory topInventory = mock(Inventory.class);
        doReturn(windowShowing(view)).when(topInventory).getHolder();
        InventoryView invView = mock(InventoryView.class);
        when(invView.getTopInventory()).thenReturn(topInventory);

        InventoryDragEvent event = mock(InventoryDragEvent.class);
        when(event.getView()).thenReturn(invView);

        listener.onDrag(event);

        verify(event).setCancelled(true);
    }

    /**
     * The fix backing the Players inventory-edit pages: {@link GuiView#editable()}'s
     * javadoc promises freedom for non-button slots only - a registered
     * {@link GuiButton} (chrome, or a page's own locked filler) must stay
     * protected even while the view is otherwise editable.
     */
    @Test
    void onClickStillCancelsARegisteredButtonSlotEvenWhenTheViewIsEditable() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        GuiView view = mock(GuiView.class);
        when(view.editable()).thenReturn(true);
        GuiButton.ClickHandler handler = mock(GuiButton.ClickHandler.class);
        GuiButton button = GuiButton.of(null, handler);
        when(view.buttonAt(4)).thenReturn(java.util.Optional.of(button));
        when(view.isLocked(4)).thenReturn(true);

        Inventory topInventory = mock(Inventory.class);
        doReturn(windowShowing(view)).when(topInventory).getHolder();
        InventoryView invView = mock(InventoryView.class);
        when(invView.getTopInventory()).thenReturn(topInventory);

        InventoryClickEvent event = mock(InventoryClickEvent.class);
        when(event.getView()).thenReturn(invView);
        when(event.getClickedInventory()).thenReturn(topInventory);
        when(event.getSlot()).thenReturn(4);
        when(event.getClick()).thenReturn(org.bukkit.event.inventory.ClickType.LEFT);
        when(event.getWhoClicked()).thenReturn(player);

        listener.onClick(event);

        verify(event).setCancelled(true);
        verify(handler).handle(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void onClickLeavesANonButtonSlotAloneInAnEditableView() {
        GuiView view = mock(GuiView.class);
        when(view.editable()).thenReturn(true);
        when(view.buttonAt(20)).thenReturn(java.util.Optional.empty());
        when(view.isLocked(20)).thenReturn(false);

        Inventory topInventory = mock(Inventory.class);
        doReturn(windowShowing(view)).when(topInventory).getHolder();
        InventoryView invView = mock(InventoryView.class);
        when(invView.getTopInventory()).thenReturn(topInventory);

        InventoryClickEvent event = mock(InventoryClickEvent.class);
        when(event.getView()).thenReturn(invView);
        when(event.getClickedInventory()).thenReturn(topInventory);
        when(event.getSlot()).thenReturn(20);

        listener.onClick(event);

        verify(event, never()).setCancelled(anyBoolean());
    }

    @Test
    void onDragStillCancelsADragThatTouchesARegisteredButtonSlotEvenWhenEditable() {
        GuiView view = mock(GuiView.class);
        when(view.editable()).thenReturn(true);
        when(view.isLocked(4)).thenReturn(true);

        Inventory topInventory = mock(Inventory.class);
        doReturn(windowShowing(view)).when(topInventory).getHolder();
        when(topInventory.getSize()).thenReturn(54);
        InventoryView invView = mock(InventoryView.class);
        when(invView.getTopInventory()).thenReturn(topInventory);

        InventoryDragEvent event = mock(InventoryDragEvent.class);
        when(event.getView()).thenReturn(invView);
        when(event.getRawSlots()).thenReturn(java.util.Set.of(20, 4));

        listener.onDrag(event);

        verify(event).setCancelled(true);
    }

    @Test
    void onDragLeavesNonButtonSlotsAloneInAnEditableView() {
        GuiView view = mock(GuiView.class);
        when(view.editable()).thenReturn(true);
        when(view.isLocked(org.mockito.ArgumentMatchers.anyInt())).thenReturn(false);

        Inventory topInventory = mock(Inventory.class);
        doReturn(windowShowing(view)).when(topInventory).getHolder();
        when(topInventory.getSize()).thenReturn(54);
        InventoryView invView = mock(InventoryView.class);
        when(invView.getTopInventory()).thenReturn(topInventory);

        InventoryDragEvent event = mock(InventoryDragEvent.class);
        when(event.getView()).thenReturn(invView);
        when(event.getRawSlots()).thenReturn(java.util.Set.of(20, 21));

        listener.onDrag(event);

        verify(event, never()).setCancelled(anyBoolean());
    }

    private InventoryCloseEvent closeEventFor(UUID playerId, InventoryCloseEvent.Reason reason) {
        GuiView view = mock(GuiView.class);
        when(view.viewerId()).thenReturn(playerId);
        Inventory inventory = mock(Inventory.class);
        doReturn(windowShowing(view)).when(inventory).getHolder();
        InventoryCloseEvent event = mock(InventoryCloseEvent.class);
        when(event.getInventory()).thenReturn(inventory);
        when(event.getReason()).thenReturn(reason);
        return event;
    }
    /** The window the GUI listener sees as an inventory's holder, showing {@code view}. */
    private static GuiWindow windowShowing(GuiView view) {
        GuiWindow window = mock(GuiWindow.class);
        when(window.current()).thenReturn(view);
        return window;
    }

}
