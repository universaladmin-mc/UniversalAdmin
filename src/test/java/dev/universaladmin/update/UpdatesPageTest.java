package dev.universaladmin.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.settings.SettingsService;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

/** What the menu asks before it installs anything. */
class UpdatesPageTest {

    private final UpdatesPage page = new UpdatesPage(mock(GuiFramework.class), RealMessages.load("en_US"), new InlineTaskScheduler(),
            mock(ActionExecutor.class), mock(SettingsService.class), mock(UpdateTexts.class));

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

    private List<String> changes(UpdateList list, String plugin) {
        return page.changes(new UpdatesPage.Row(plugin == null ? null : list.find(plugin).orElseThrow(), list)).stream()
                .<Component>map(line -> line).map(PlainTextComponentSerializer.plainText()::serialize).toList();
    }
}
