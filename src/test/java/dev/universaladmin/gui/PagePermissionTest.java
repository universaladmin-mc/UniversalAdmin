package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.permission.PermissionNode;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Whoever reaches a page some other way than its button, or has it open while the permission is taken away, does not see it. */
class PagePermissionTest {

    private static final PermissionNode PAGE = PermissionNode.core("test.page");
    private static final PermissionNode BUTTON = PermissionNode.core("test.button");

    private final Player viewer = mock(Player.class);
    private final GuiView view = mock(GuiView.class);
    private final GuiButton.ClickHandler handler = mock(GuiButton.ClickHandler.class);
    private int drawn;
    private GuiPage page;

    private final class Page extends AbstractGuiPage {

        Page() {
            super(GuiPageId.core("test"), null, RealMessages.load("en_US"));
        }

        @Override
        protected boolean mayOpen(Player player) {
            return hasOneOf(player, PAGE);
        }

        /** The first thing that is asked for when a page is drawn. */
        @Override
        protected Component title(Player player) {
            drawn++;
            throw new UnsupportedOperationException("drawing needs a server");
        }

        @Override
        protected void renderContent(GuiRenderContext context) {
        }
    }

    @BeforeEach
    void pageIsOpen() {
        page = new Page();
        when(viewer.getUniqueId()).thenReturn(UUID.randomUUID());
        when(viewer.locale()).thenReturn(Locale.US);
        when(view.page()).thenReturn(page);
        GuiWindow window = mock(GuiWindow.class);
        when(window.current()).thenReturn(view);
        Inventory inventory = mock(Inventory.class);
        when(inventory.getHolder()).thenReturn(window);
        InventoryView open = mock(InventoryView.class);
        when(open.getTopInventory()).thenReturn(inventory);
        when(viewer.getOpenInventory()).thenReturn(open);
    }

    @Test
    void aPageThatIsNotTheirsToSeeIsNotDrawnAndClosesTheMenu() {
        page.open(viewer);

        assertEquals(0, drawn);
        assertTrue(told().contains("You do not have permission to see this page."), told());
        verify(viewer).closeInventory();
    }

    @Test
    void afterThePermissionIsGoneNothingOnThePageWorksAnyMore() {
        GuiButton.of(null, handler).handle(click());

        verify(handler, never()).handle(any());
        verify(viewer).closeInventory();
        assertTrue(told().contains("You do not have permission to see this page."), told());
    }

    /** Only the button is gone, so the page is drawn again without it. */
    @Test
    void aButtonWhosePermissionIsGoneSaysSo() {
        when(viewer.hasPermission(PAGE.value())).thenReturn(true);
        try {
            new GuiButton(null, BUTTON, handler).handle(click());
        } catch (RuntimeException drawing) {
            // As far as it gets without a server.
        }

        verify(handler, never()).handle(any());
        verify(viewer, never()).closeInventory();
        assertTrue(told().contains("You do not have permission to do that."), told());
    }

    @Test
    void whoeverHasThePermissionJustClicks() {
        when(viewer.hasPermission(PAGE.value())).thenReturn(true);
        when(viewer.hasPermission(BUTTON.value())).thenReturn(true);
        new GuiButton(null, BUTTON, handler).handle(click());

        verify(handler).handle(any());
        verify(viewer, never()).sendMessage(any(Component.class));
    }

    /**
     * A page that does not say who may see it is open to whoever finds a way
     * to it: from another page, with a command, through "back".
     */
    @Test
    void everyPageSaysWhoMaySeeIt() throws IOException, URISyntaxException {
        Path classes = Path.of(MainMenuPage.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        List<String> silent;
        int[] pages = new int[1];
        try (Stream<Path> files = Files.walk(classes)) {
            silent = files.map(file -> classes.relativize(file).toString().replace('\\', '/'))
                    .filter(name -> name.endsWith("Page.class"))
                    .map(name -> assertDoesNotThrow(() -> Class.forName(name.replace('/', '.').replaceAll("\\.class$", ""), false,
                            getClass().getClassLoader())))
                    .filter(type -> AbstractGuiPage.class.isAssignableFrom(type) && !Modifier.isAbstract(type.getModifiers()))
                    .peek(type -> pages[0]++)
                    .filter(type -> Stream.of(type.getDeclaredMethods()).noneMatch(method -> method.getName().equals("mayOpen")))
                    .map(Class::getSimpleName).toList();
        }

        assertTrue(pages[0] > 50, "only " + pages[0] + " pages found");
        assertEquals(List.of(), silent);
    }

    private GuiClickContext click() {
        return new GuiClickContext(viewer, GuiClickType.LEFT, new GuiSession(viewer.getUniqueId()), view);
    }

    private String told() {
        ArgumentCaptor<Component> message = ArgumentCaptor.forClass(Component.class);
        verify(viewer).sendMessage(message.capture());
        return PlainTextComponentSerializer.plainText().serialize(message.getValue());
    }
}
