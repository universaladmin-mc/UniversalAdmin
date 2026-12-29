package dev.universaladmin.modules.settings.gui;

import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.modules.settings.SettingsPermissions;
import dev.universaladmin.settings.SetSettingAction;
import dev.universaladmin.settings.SettingChange;
import dev.universaladmin.settings.SettingTexts;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** What was changed and applies after the next restart: what is so now, what will be then, and a click takes it back. */
final class WaitingForRestartPage extends AbstractListGuiPage<SettingChange> {

    private final SettingsGuiContext ctx;

    WaitingForRestartPage(SettingsGuiContext ctx) {
        super(GuiPageId.core("settings.waiting"), ctx.framework(), ctx.messages(), ctx.scheduler());
        this.ctx = ctx;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, SettingsPermissions.MANAGE);
    }

    @Override
    protected Component title(Player viewer) {
        return text("settings.gui.waiting.title");
    }

    @Override
    protected CompletableFuture<List<SettingChange>> loadItems(Player viewer) {
        return CompletableFuture.completedFuture(ctx.settings().waitingForRestart());
    }

    @Override
    protected GuiItem emptyItem(Player viewer) {
        return nothingHere(text("settings.gui.waiting.none"), text("settings.gui.waiting.none-hint"));
    }

    @Override
    protected GuiItem render(SettingChange change) {
        String path = change.definition().key().configPath();
        List<Component> lore = new ArrayList<>();
        lore.add(text("settings.gui.waiting.now", SettingTexts.value(messages, path, change.oldValue())));
        lore.add(text("settings.gui.waiting.then", SettingTexts.value(messages, path, change.newValue())));
        if (!change.definition().sensitive()) {
            lore.add(text("settings.gui.waiting.take-back"));
        }
        return GuiItem.of(Material.CLOCK, text("settings.gui.section.name", SettingTexts.name(messages, path)), lore);
    }

    @Override
    protected void onSelect(GuiClickContext context, SettingChange change) {
        if (change.definition().sensitive()) {
            return;
        }
        GuiActions.runAndReport(ctx.actionExecutor(), ctx.scheduler(), messages, context.viewer(), SetSettingAction.ID,
                new SetSettingAction.Input(change.definition().key().configPath(), change.oldValue()), null, () -> this.open(context.viewer()));
    }
}
