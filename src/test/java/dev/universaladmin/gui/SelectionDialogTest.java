package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.junit.jupiter.api.Test;

/** "Back" on a list of choices used to skip the page that had opened it. */
class SelectionDialogTest {

    private final Player viewer = mock(Player.class);
    private final GuiSession session = new GuiSession(UUID.randomUUID());
    private final GuiPage caller = mock(GuiPage.class);

    @Test
    void backLeadsToThePageTheListWasOpenedFrom() {
        session.pushHistory(() -> { });
        session.pushHistory(callerShown());

        new GuiClickContext(viewer, GuiClickType.LEFT, session, mock(GuiView.class)).back();

        verify(caller).open(viewer);
        assertTrue(session.hasHistory(), "and one more step goes where the calling page's own back button goes");
    }

    @Test
    void aChoiceLeavesNoStaleStepBehind() {
        Runnable backToCaller = callerShown();
        session.pushHistory(backToCaller);
        List<String> chosen = new ArrayList<>();

        SelectionDialog.<String>leaving(session, backToCaller, (context, choice) -> {
            assertFalse(session.hasHistory(), "already gone when the choice is handled");
            chosen.add(choice);
        }).accept(null, "rain");

        assertEquals(List.of("rain"), chosen);
    }

    /** E.g. a staff tool's list, opened from the hotbar. */
    @Test
    void withoutAPageThereIsNothingToGoBackTo() {
        showing(mock(Inventory.class));

        assertNull(ConfirmationDialog.callerReopener(viewer));
    }

    private Runnable callerShown() {
        GuiView view = mock(GuiView.class);
        when(view.page()).thenReturn(caller);
        GuiWindow window = mock(GuiWindow.class);
        when(window.current()).thenReturn(view);
        Inventory inventory = mock(Inventory.class);
        when(inventory.getHolder()).thenReturn(window);
        showing(inventory);
        return ConfirmationDialog.callerReopener(viewer);
    }

    private void showing(Inventory top) {
        InventoryView open = mock(InventoryView.class);
        when(open.getTopInventory()).thenReturn(top);
        when(viewer.getOpenInventory()).thenReturn(open);
    }
}
