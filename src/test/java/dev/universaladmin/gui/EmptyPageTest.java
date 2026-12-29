package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import dev.universaladmin.permission.PermissionNode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** A page whose buttons all need a permission the viewer lacks was black from top to bottom. */
class EmptyPageTest {

    private static final int MIDDLE = GuiLayout.CENTER_SLOT;
    private static final PermissionNode NODE = PermissionNode.core("test.button");

    private final Player viewer = mock(Player.class);
    private final Map<Integer, ItemStack> slots = new HashMap<>();
    private final GuiItem icon = item();
    private final GuiItem explanation = item();
    private final GuiButton button = new GuiButton(icon, NODE, click -> { });
    private GuiView view;

    @BeforeEach
    void drawFrame() {
        Inventory inventory = mock(Inventory.class);
        when(inventory.getSize()).thenReturn(GuiLayout.SIZE);
        doAnswer(call -> slots.put(call.getArgument(0), call.getArgument(1))).when(inventory).setItem(anyInt(), any());
        GuiWindow window = mock(GuiWindow.class);
        when(window.getInventory()).thenReturn(inventory);
        view = new GuiView(mock(GuiPage.class), window, GuiObjections.none());
        when(window.current()).thenReturn(view);
        view.place(GuiLayout.CLOSE_SLOT, icon);
        view.frameDrawn();
    }

    @Test
    void whatNeedsAPermissionTheyLackLeavesAnExplanation() {
        view.place(20, button, viewer);

        assertTrue(explained());
    }

    @Test
    void soDoesARowWithoutAButtonForThem() {
        GuiRows.place(view, viewer, 0, 0, GuiGlass.RED, Component.text("Punish"), List.of(button));

        assertTrue(explained());
    }

    @Test
    void onePermissionIsEnoughForAPageWithoutIt() {
        when(viewer.hasPermission(NODE.value())).thenReturn(true);
        view.place(20, button, viewer);

        assertFalse(explained());
    }

    /** A list without entries says so itself, and that has nothing to do with permissions. */
    @Test
    void aPageThatIsEmptyForEverybodyIsLeftAlone() {
        assertFalse(explained());
    }

    @Test
    void whatComesAMomentLaterTakesItsPlace() {
        view.place(20, button, viewer);
        assertTrue(explained());

        GuiItem black = item();
        try (MockedStatic<GuiItem> panes = mockStatic(GuiItem.class)) {
            panes.when(() -> GuiItem.pane(GuiGlass.BLACK)).thenReturn(black);
            view.place(40, icon);
        }

        assertTrue(slots.get(MIDDLE) == black.itemStack() && slots.get(40) == icon.itemStack());
    }

    private boolean explained() {
        view.explainEmptiness(() -> explanation);
        return slots.get(MIDDLE) == explanation.itemStack();
    }

    private static GuiItem item() {
        GuiItem item = mock(GuiItem.class);
        ItemStack stack = mock(ItemStack.class);
        when(item.itemStack()).thenReturn(stack);
        return item;
    }
}
