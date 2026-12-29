package dev.universaladmin.modules.players.inventory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.players.PlayerPermissions;
import dev.universaladmin.modules.players.action.PlayerActionIds;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** How an editing session ends - nothing the staff member did in the last tick may get lost on the way. */
class LiveInventoryServiceTest {

    private static final List<LiveInventorySlot> SLOTS = List.of(new LiveInventorySlot(10, 0));

    private final ActionExecutor executor = mock(ActionExecutor.class);
    private final MessageService messages = mock(MessageService.class);
    private final LiveInventoryService service = new LiveInventoryService(executor, mock(TaskScheduler.class), messages);

    private final ItemStack[] targetItems = new ItemStack[9];
    private final ItemStack[] staffItems = new ItemStack[9];
    private final Player target = player(targetItems);
    private final Player staff = player(staffItems);
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        bukkit = Mockito.mockStatic(Bukkit.class);
        bukkit.when(() -> Bukkit.getPlayer(target.getUniqueId())).thenReturn(target);
        bukkit.when(() -> Bukkit.getPlayer(staff.getUniqueId())).thenReturn(staff);
        when(executor.execute(any(), any(), any())).thenReturn(new CompletableFuture<>());
        when(messages.get(any(Player.class), any(MessageKey.class), any(Object[].class))).thenReturn("");
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    @Test
    void theLastChangeReachesAPlayerWhoLeaves() {
        ItemStack[] shown = new ItemStack[54];
        GuiView view = view(shown, true);
        service.start(view, staff, target, LiveInventoryKind.INVENTORY, true, SLOTS);

        shown[10] = new FakeItem(Material.DIAMOND, 5);
        service.onQuit(new PlayerQuitEvent(target, (net.kyori.adventure.text.Component) null, PlayerQuitEvent.QuitReason.DISCONNECTED));

        assertEquals(new FakeItem(Material.DIAMOND, 5), targetItems[0]);
        verify(staff).closeInventory();
        verify(executor).execute(eq(PlayerActionIds.INVENTORY_EDIT), any(), any());
    }

    @Test
    void theLastChangeOfAStaffMemberWhoLeavesStillCounts() {
        targetItems[0] = new FakeItem(Material.DIAMOND, 5);
        ItemStack[] shown = new ItemStack[54];
        GuiView view = view(shown, false);
        service.start(view, staff, target, LiveInventoryKind.INVENTORY, true, SLOTS);

        shown[10] = null;
        staffItems[0] = new FakeItem(Material.DIAMOND, 5);
        service.onQuit(new PlayerQuitEvent(staff, (net.kyori.adventure.text.Component) null, PlayerQuitEvent.QuitReason.DISCONNECTED));

        assertNull(targetItems[0]);
        verify(executor).execute(eq(PlayerActionIds.INVENTORY_EDIT), any(), any());
    }

    @Test
    void openingAnotherEditorKeepsTheChangesOfTheFirst() {
        ItemStack[] shown = new ItemStack[54];
        service.start(view(shown, true), staff, target, LiveInventoryKind.INVENTORY, true, SLOTS);

        shown[10] = new FakeItem(Material.DIAMOND, 5);
        ItemStack[] shownNext = new ItemStack[54];
        service.start(view(shownNext, true), staff, target, LiveInventoryKind.INVENTORY, true, SLOTS);

        assertEquals(new FakeItem(Material.DIAMOND, 5), targetItems[0]);
        assertEquals(new FakeItem(Material.DIAMOND, 5), shownNext[10]);
    }

    @Test
    void aViewOnlyEditorDoesNotPaintIntoThePageOpenedAfterIt() {
        // Both pages share one window (ADR 0027), so the inventory of the
        // editor's view holds the next page's buttons by now.
        targetItems[0] = new FakeItem(Material.DIAMOND, 5);
        ItemStack[] window = new ItemStack[54];
        service.start(view(window, false), staff, target, LiveInventoryKind.INVENTORY, false, SLOTS);

        window[10] = new FakeItem(Material.BOOK, 1);
        service.tick();

        assertEquals(new FakeItem(Material.BOOK, 1), window[10]);
        assertEquals(new FakeItem(Material.DIAMOND, 5), targetItems[0]);
        verify(executor, never()).execute(any(), any(), any());
    }

    /** What was changed until then stays, and is in the audit log. */
    @Test
    void whoLosesThePermissionIsOutOfTheEditor() {
        ItemStack[] shown = new ItemStack[54];
        service.start(view(shown, true), staff, target, LiveInventoryKind.INVENTORY, true, SLOTS);
        shown[10] = new FakeItem(Material.DIAMOND, 5);
        service.tick();
        verify(staff, never()).closeInventory();

        when(staff.hasPermission(PlayerPermissions.INVENTORY_EDIT.value())).thenReturn(false);
        service.tick();

        verify(staff).closeInventory();
        verify(messages).get(eq(staff), eq(MessageKey.of("error.no-permission")), any(Object[].class));
        ArgumentCaptor<ActionContext> by = ArgumentCaptor.forClass(ActionContext.class);
        verify(executor).execute(eq(PlayerActionIds.INVENTORY_EDIT), by.capture(), any());
        assertTrue(by.getValue().actor().hasPermission(PlayerPermissions.INVENTORY_EDIT), "or the change would not be recorded");

        shown[10] = null;
        service.tick();
        assertEquals(new FakeItem(Material.DIAMOND, 5), targetItems[0], "nothing reaches the player any more");
    }

    @Test
    void whoMayNotEvenLookAnyMoreSeesNothingMore() {
        ItemStack[] shown = new ItemStack[54];
        service.start(view(shown, true), staff, target, LiveInventoryKind.INVENTORY, false, SLOTS);
        when(staff.hasPermission(PlayerPermissions.INVENTORY_VIEW.value())).thenReturn(false);

        targetItems[0] = new FakeItem(Material.DIAMOND, 5);
        service.tick();

        assertNull(shown[10]);
        verify(staff).closeInventory();
        verify(messages).get(eq(staff), eq(MessageKey.of("gui.not-allowed")), any(Object[].class));
    }

    private GuiView view(ItemStack[] items, boolean open) {
        Inventory inventory = LiveInventorySessionTest.inventory(Inventory.class, items);
        GuiView view = mock(GuiView.class);
        when(view.getInventory()).thenReturn(inventory);
        when(view.isOpenFor(staff)).thenReturn(open);
        return view;
    }

    private static Player player(ItemStack[] items) {
        Player player = mock(Player.class);
        PlayerInventory inventory = LiveInventorySessionTest.inventory(PlayerInventory.class, items);
        UUID id = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(id);
        when(player.getName()).thenReturn("Steve");
        when(player.getInventory()).thenReturn(inventory);
        when(player.isOnline()).thenReturn(true);
        when(player.hasPermission(any(String.class))).thenReturn(true);
        doAnswer(call -> null).when(player).closeInventory();
        return player;
    }
}
