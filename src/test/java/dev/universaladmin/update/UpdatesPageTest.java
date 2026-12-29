package dev.universaladmin.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiClickType;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

/** What the menu says about the updates, and what it asks before it installs one. */
class UpdatesPageTest {

    private final ActionExecutor actions = mock(ActionExecutor.class);
    private final SettingsService settings = mock(SettingsService.class);
    private final UpdatesPage page = new UpdatesPage(mock(GuiFramework.class), RealMessages.load("en_US"), new InlineTaskScheduler(),
            actions, settings, mock(UpdateTexts.class));

    /** Only that some UniversalAdmin comes along was said, not which one. */
    @Test
    void theUniversalAdminThatComesWithAnExtensionIsNamedAndMarked() {
        UpdateBench bench = new UpdateBench("3.0.0")
                .official("universaladmin-tab", "2.0.0", "3.0.0", "needs-universaladmin-3.0.0.txt")
                .official("universaladmin-vault", "2.0.0", "2.0.0")
                .release(UpdateBench.CORE, "3.0.0", "needs-universaladmin-tab-3.0.0.txt", "needs-universaladmin-vault-2.1.0.txt");

        assertEquals(List.of("universaladmin-tab 2.0.0 → 3.0.0 (new major version)",
                "Needs the new UniversalAdmin, which is installed with it:",
                "UniversalAdmin 2.5.0 → 3.0.0 (new major version)",
                "universaladmin-vault 2.0.0 will not run with it,", "only 2.1.0 or newer"), changes(bench.look(), "universaladmin-tab"));
    }

    @Test
    void installingEverythingListsEverything() {
        UpdateList list = new UpdateBench("2.6.0").extension("Tab", "2.0.0", "2.1.0").extension("Vault", "2.0.0", "2.0.0").look();

        assertEquals(List.of("UniversalAdmin 2.5.0 → 2.6.0", "Tab 2.0.0 → 2.1.0"), changes(list, null));
        assertEquals(List.of("UniversalAdmin 2.5.0 → 2.6.0"), changes(list, UpdateBench.CORE));
    }

    @Test
    void theNameOfAPluginSaysHowItIs() {
        UpdateBench bench = new UpdateBench("2.5.0").extension("Vault", "2.0.0", "2.1.0")
                .extension("Tab", "2.0.0", "3.0.0", "needs-universaladmin-9.0.0.txt");

        assertEquals(List.of("Tab: 3.0.0 cannot be installed", "UniversalAdmin: 2.5.0, up to date", "Vault: 2.0.0 → 2.1.0"),
                bench.look().entries().stream().map(page::name).map(UpdatesPageTest::plain).sorted().toList());
    }

    /** Whoever plays on a phone or a console has no right click. */
    @Test
    void aLeftClickLeadsToWhatIsNewAsWell() {
        UpdateList list = new UpdateBench("2.5.0").extension("Vault", "2.0.0", "2.1.0")
                .extension("Tab", "2.0.0", "3.0.0", "needs-universaladmin-9.0.0.txt").look();

        assertEquals(1, click(list, "Tab", GuiClickType.LEFT).size(), "nothing to install, so there is only the link");
        assertEquals(1, click(list, "Vault", GuiClickType.RIGHT).size());
        verifyNoInteractions(actions);

        when(settings.get(CoreSettings.GUI_CONFIRMATIONS)).thenReturn(false);
        when(actions.execute(eq(ApplyUpdateAction.ID), any(), eq("Vault"))).thenReturn(new CompletableFuture<>());
        List<String> said = click(list, "Vault", GuiClickType.LEFT);
        assertEquals("What is new in Vault 2.1.0: " + list.find("Vault").orElseThrow().releaseNotes().orElseThrow(), said.getFirst());
        verify(actions).execute(eq(ApplyUpdateAction.ID), any(), eq("Vault"));
    }

    /** What the player reads in the chat after a click on {@code plugin}. */
    private List<String> click(UpdateList list, String plugin, GuiClickType type) {
        List<String> said = new ArrayList<>();
        Player viewer = mock(Player.class, call -> {
            if (call.getMethod().getName().equals("sendMessage") && call.getArgument(0) instanceof Component message) {
                said.add(plain(message));
            }
            return switch (call.getMethod().getName()) {
                case "getUniqueId" -> new UUID(0, 1);
                case "getName" -> "Admin";
                case "locale" -> Locale.US;
                default -> org.mockito.Mockito.RETURNS_DEFAULTS.answer(call);
            };
        });
        GuiClickContext context = mock(GuiClickContext.class);
        when(context.viewer()).thenReturn(viewer);
        when(context.clickType()).thenReturn(type);
        page.onSelect(context, new UpdatesPage.Row(list.find(plugin).orElseThrow(), list));
        return said;
    }

    private static String plain(Component text) {
        return PlainTextComponentSerializer.plainText().serialize(text);
    }

    private List<String> changes(UpdateList list, String plugin) {
        return page.changes(new UpdatesPage.Row(plugin == null ? null : list.find(plugin).orElseThrow(), list)).stream()
                .map(UpdatesPageTest::plain).toList();
    }
}
