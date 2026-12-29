package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A slow database made a page the player had already left open again, over whatever they did since. */
class GuiActionsStillThereTest {

    private final Player viewer = mock(Player.class);
    private final GuiPage page = mock(GuiPage.class);
    private int opened;

    @BeforeEach
    void online() {
        when(viewer.isOnline()).thenReturn(true);
    }

    @Test
    void whatWasLoadedIsShownOnlyToWhoStillWaitsForIt() {
        showing(window(page));
        List<String> shown = new ArrayList<>();
        Consumer<String> next = GuiActions.ifStillThere(viewer, (Consumer<String>) shown::add);

        next.accept("a list");
        showing(mock(Inventory.class));
        next.accept("too late");

        assertEquals(List.of("a list"), shown);
    }

    @Test
    void nothingHappensForWhoLeftTheServer() {
        showing(window(page));
        Runnable next = next();
        when(viewer.isOnline()).thenReturn(false);

        next.run();

        assertEquals(0, opened);
    }

    @Test
    void whoWaitsOnThePageSeesItAgain() {
        showing(window(page));
        Runnable next = next();

        next.run();

        assertEquals(1, opened);
    }

    @Test
    void aPageThatDrewItselfAnewInTheMeantimeIsStillTheSame() {
        showing(window(page));
        Runnable next = next();
        showing(window(page));

        next.run();

        assertEquals(1, opened);
    }

    @Test
    void whoClosedThePageIsLeftAlone() {
        GuiWindow window = window(page);
        showing(window);
        Runnable next = next();
        when(window.wasLeft()).thenReturn(true);
        nothingOpen();

        next.run();

        assertEquals(0, opened);
    }

    @Test
    void whoWentToAnotherPageStaysThere() {
        showing(window(page));
        Runnable next = next();
        showing(window(mock(GuiPage.class)));

        next.run();

        assertEquals(0, opened);
    }

    @Test
    void aChestOpenedInTheMeantimeStaysOpen() {
        showing(window(page));
        Runnable next = next();
        showing(mock(Inventory.class));

        next.run();

        assertEquals(0, opened);
    }

    /** Its top is a crafting inventory like the player's own, only bigger. */
    @Test
    void soDoesAWorkbench() {
        showing(window(page));
        Runnable next = next();
        CraftingInventory workbench = mock(CraftingInventory.class);
        when(workbench.getSize()).thenReturn(10);
        showing(workbench);

        next.run();

        assertEquals(0, opened);
    }

    /** The server closes the menu of whoever is teleported - "Teleport to Spawn" comes back to its page. */
    @Test
    void aTeleportDoesNotCountAsLeaving() {
        showing(window(page));
        Runnable next = next();
        nothingOpen();

        next.run();

        assertEquals(1, opened);
    }

    /** The next page is drawn into the same window, and the teleport closes that one. */
    @Test
    void aTeleportThatClosesAnotherPageDoesNotBringBackTheEarlierOne() {
        GuiWindow window = window(page);
        showing(window);
        Runnable next = next();
        GuiView mainMenu = new GuiView(mock(GuiPage.class), window, GuiObjections.none());
        when(window.current()).thenReturn(mainMenu);
        nothingOpen();

        next.run();

        assertEquals(0, opened);
    }

    @Test
    void theAnswerOfAFormComesBackUnlessSomethingElseIsOpenByThen() {
        nothingOpen();
        Runnable next = next();
        next.run();
        assertEquals(1, opened);

        showing(window(mock(GuiPage.class)));
        next.run();
        assertEquals(1, opened);
    }

    private Runnable next() {
        return GuiActions.ifStillThere(viewer, () -> opened++);
    }

    private void nothingOpen() {
        CraftingInventory own = mock(CraftingInventory.class);
        when(own.getSize()).thenReturn(5);
        showing(own);
    }

    private void showing(GuiWindow window) {
        Inventory top = mock(Inventory.class);
        when(top.getHolder()).thenReturn(window);
        showing(top);
    }

    private void showing(Inventory top) {
        InventoryView open = mock(InventoryView.class);
        when(open.getTopInventory()).thenReturn(top);
        when(viewer.getOpenInventory()).thenReturn(open);
    }

    private static GuiWindow window(GuiPage page) {
        GuiWindow window = mock(GuiWindow.class);
        GuiView view = new GuiView(page, window, GuiObjections.none());
        when(window.current()).thenReturn(view);
        return window;
    }
}
