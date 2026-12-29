package dev.universaladmin.modules.backups.gui;

import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.EmptySlotPlaceholder;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.modules.backups.BackupContents;
import dev.universaladmin.modules.backups.BackupService;
import dev.universaladmin.modules.backups.BackupSummary;
import dev.universaladmin.modules.backups.BackupsPermissions;
import dev.universaladmin.modules.backups.RestoreOrder;
import dev.universaladmin.modules.backups.RestoreScope;
import dev.universaladmin.modules.backups.action.BackupActionIds;
import dev.universaladmin.modules.backups.action.TakeBackupItemAction;
import dev.universaladmin.modules.backups.action.TeleportToBackupAction;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * One backup from the inside, laid out like the player's own inventory
 * screen: storage in the top three rows, the hotbar below, then helmet,
 * chestplate, leggings, boots and offhand - the same places as in the live
 * inventory of a player. The second tab is the ender chest. Read-only; a
 * click on an item gives the player (not the viewer) a copy.
 */
final class BackupDetailPage extends AbstractGuiPage {

    private static final GuiPageId ID = GuiPageId.core("backups.detail");

    private static final int HOTBAR_ROW = GuiLayout.CONTENT_START_SLOT + 27;
    private static final int TAB_SLOT = GuiLayout.TOOL_LEFT_1;
    private static final int HELMET_SLOT = 46;
    private static final int TELEPORT_SLOT = GuiLayout.TOOL_RIGHT_1;
    private static final int PARTS_SLOT = GuiLayout.TOOL_RIGHT_2;
    private static final int RESTORE_SLOT = GuiLayout.TOOL_RIGHT_3;

    /** Helmet to offhand: the {@code PlayerInventory} index, its text and the shape of the empty slot. */
    private enum Worn {
        HELMET(39, "helmet", Material.LEATHER_HELMET),
        CHESTPLATE(38, "chestplate", Material.LEATHER_CHESTPLATE),
        LEGGINGS(37, "leggings", Material.LEATHER_LEGGINGS),
        BOOTS(36, "boots", Material.LEATHER_BOOTS),
        OFFHAND(40, "offhand", null);

        private final int index;
        private final String key;
        private final Material shape;

        Worn(int index, String key, Material shape) {
            this.index = index;
            this.key = key;
            this.shape = shape;
        }
    }

    private final BackupsGuiContext ctx;
    private final BackupSummary backup;
    private final boolean enderChest;

    BackupDetailPage(BackupsGuiContext ctx, BackupSummary backup, boolean enderChest) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
        this.backup = backup;
        this.enderChest = enderChest;
    }

    @Override
    protected Component title(Player viewer) {
        return text(enderChest ? "backups.gui.detail.title-ender-chest" : "backups.gui.detail.title", backup.playerName(), String.valueOf(backup.id()));
    }

    @Override
    protected GuiItem header(Player viewer) {
        return header(backup);
    }

    private GuiItem header(BackupSummary summary) {
        List<Component> lore = new ArrayList<>(ctx.texts().describe(summary));
        lore.add(text("backups.gui.field.condition", String.valueOf(Math.round(summary.vitals().health())), String.valueOf(summary.vitals().food())));
        return GuiItem.of(BackupTexts.icon(summary.cause()),
                text("backups.gui.list.entry-of", String.valueOf(summary.id()), summary.playerName()).append(ctx.texts().cause(summary.cause())), lore);
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        view.place(GuiLayout.contentSlot(GuiLayout.contentSize() / 2), GuiItem.of(framework.icons().loading(), text("gui.loading")));
        ctx.backups().load(backup.id()).thenCombine(ctx.restores().waitingFor(backup.playerId()), Shown::new)
                .whenComplete((shown, error) -> ctx.scheduler().runOnMainThread(() -> {
                    if (!view.isOpenFor(viewer)) {
                        return;
                    }
                    view.clearContentArea();
                    if (error != null || shown.backup().isEmpty()) {
                        view.place(GuiLayout.contentSlot(GuiLayout.contentSize() / 2), GuiItem.of(framework.icons().error(),
                                error != null ? text("gui.error") : text("backups.action.not-found", String.valueOf(backup.id()))));
                        return;
                    }
                    draw(view, viewer, shown.backup().get(), shown.waiting().orElse(null));
                }));
    }

    private record Shown(Optional<BackupService.Loaded> backup, Optional<RestoreOrder> waiting) {
    }

    private void draw(GuiView view, Player viewer, BackupService.Loaded loaded, RestoreOrder waiting) {
        BackupSummary summary = loaded.summary();
        view.place(GuiLayout.HEADER_SLOT, header(summary));
        BackupContents.Part part = enderChest ? loaded.contents().enderChest() : loaded.contents().inventory();
        if (part == null) {
            view.place(GuiLayout.contentSlot(GuiLayout.contentSize() / 2), GuiItem.of(framework.icons().error(),
                    text("backups.gui.detail.unreadable"), List.of(text("backups.gui.detail.unreadable-hint"))));
        } else if (enderChest) {
            for (int slot = 0; slot < part.items().length && slot < 27; slot++) {
                item(view, viewer, GuiLayout.contentSlot(slot), part, slot);
            }
        } else {
            for (int slot = 9; slot <= 35; slot++) {
                item(view, viewer, slot, part, slot);
            }
            for (int slot = 0; slot <= 8; slot++) {
                item(view, viewer, HOTBAR_ROW + slot, part, slot);
            }
            for (Worn worn : Worn.values()) {
                worn(view, viewer, part, worn);
            }
        }
        view.place(TAB_SLOT, tab(), viewer);
        if (summary.place().hasPosition()) {
            view.place(TELEPORT_SLOT, new GuiButton(GuiItem.of(Material.COMPASS, text("backups.gui.detail.teleport"),
                    List.of(text("backups.gui.detail.teleport-hint"))), BackupsPermissions.TELEPORT, click -> {
                        click.viewer().closeInventory();
                        GuiActions.runAndReport(ctx.actionExecutor(), ctx.scheduler(), messages, click.viewer(), BackupActionIds.TELEPORT,
                                new TeleportToBackupAction.Input(summary.playerId(), summary.playerName(), summary.id()), null, () -> { });
                    }), viewer);
        }
        if (waiting != null) {
            view.place(RESTORE_SLOT, WaitingRestoreButton.of(ctx, viewer, waiting, this), viewer);
            return;
        }
        RestoreDialog restore = new RestoreDialog(ctx, loaded, this);
        view.place(PARTS_SLOT, new GuiButton(GuiItem.of(Material.CHEST, text("backups.gui.detail.parts"),
                List.of(text("backups.gui.detail.parts-hint"))), BackupsPermissions.RESTORE,
                click -> click.open(new BackupPartsPage(ctx, loaded))).against(BackupActionIds.RESTORE, player()), viewer);
        view.place(RESTORE_SLOT, new GuiButton(GuiItem.of(Material.LIME_CONCRETE, text("backups.gui.detail.restore"),
                restore.lines(RestoreScope.EVERYTHING)), BackupsPermissions.RESTORE,
                click -> restore.confirm(click.viewer(), RestoreScope.EVERYTHING, false)).against(BackupActionIds.RESTORE, player()), viewer);
    }

    private ActionTarget player() {
        return ActionTarget.player(backup.playerId(), backup.playerName());
    }

    private GuiButton tab() {
        GuiItem item = enderChest
                ? GuiItem.of(Material.CHEST, text("backups.gui.detail.tab-inventory"),
                        List.of(text("backups.gui.field.items", String.valueOf(backup.counts().items()), String.valueOf(backup.counts().slots()))))
                : GuiItem.of(Material.ENDER_CHEST, text("backups.gui.detail.tab-ender-chest"),
                        List.of(text("backups.gui.field.ender-chest", String.valueOf(backup.counts().enderSlots()))));
        // Another side of the same page, not a step further: "back" still leads to the list.
        return GuiButton.of(item, click -> new BackupDetailPage(ctx, backup, !enderChest).open(click.viewer()));
    }

    private void worn(GuiView view, Player viewer, BackupContents.Part part, Worn worn) {
        int slot = HELMET_SLOT + worn.ordinal();
        if (part.item(worn.index) != null || part.unreadable().contains(worn.index)) {
            item(view, viewer, slot, part, worn.index);
            return;
        }
        Component label = text("backups.gui.detail.empty." + worn.key);
        view.place(slot, worn.shape == null ? EmptySlotPlaceholder.offhand(label) : EmptySlotPlaceholder.armor(worn.shape, label));
    }

    private void item(GuiView view, Player viewer, int slot, BackupContents.Part part, int index) {
        ItemStack stored = part.item(index);
        if (stored == null) {
            if (part.unreadable().contains(index)) {
                view.place(slot, GuiItem.of(Material.BARRIER, text("backups.gui.detail.item-unreadable"),
                        List.of(text("backups.gui.detail.item-unreadable-hint"))));
            } else {
                // Really empty, like in the inventory this mirrors - not the black pane of unused space.
                view.getInventory().setItem(slot, null);
            }
            return;
        }
        // Not greyed out like a button: the page is there to show the item.
        if (!viewer.hasPermission(BackupsPermissions.TAKE.value())
                || ctx.actionExecutor().objection(GuiActions.contextFor(viewer), BackupActionIds.TAKE_ITEM, player()).isPresent()) {
            view.place(slot, new GuiItem(stored));
            return;
        }
        TakeBackupItemAction.Input input = new TakeBackupItemAction.Input(backup.playerId(), backup.playerName(), backup.id(), enderChest, index,
                stored.translationKey(), stored.getAmount());
        ItemStack shown = stored.clone();
        shown.editMeta(meta -> {
            List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
            lore.add(text("backups.gui.detail.take-hint", backup.playerName()).decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
        });
        view.place(slot, new GuiButton(new GuiItem(shown), BackupsPermissions.TAKE, click -> GuiActions.runAndReport(
                ctx.actionExecutor(), ctx.scheduler(), messages, click.viewer(), BackupActionIds.TAKE_ITEM, input, null, () -> { })), viewer);
    }
}
