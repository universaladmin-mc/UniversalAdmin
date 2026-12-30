package dev.universaladmin.modules.backups.gui;

import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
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
import dev.universaladmin.modules.backups.BackupTimes;
import dev.universaladmin.modules.backups.BackupsPermissions;
import dev.universaladmin.modules.backups.Handout;
import dev.universaladmin.modules.backups.RestoreOrder;
import dev.universaladmin.modules.backups.RestoreScope;
import dev.universaladmin.modules.backups.action.BackupActionIds;
import dev.universaladmin.modules.backups.action.TakeBackupItemAction;
import dev.universaladmin.modules.backups.action.TeleportToBackupAction;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemLore;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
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
 * click on an item gives the player (not the viewer) a copy, and asks first
 * if they got it before.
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
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, BackupsPermissions.VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        return text(enderChest ? "backups.gui.detail.title-ender-chest" : "backups.gui.detail.title", backup.playerName(), String.valueOf(backup.id()));
    }

    @Override
    protected GuiItem header(Player viewer) {
        return header(viewer, backup);
    }

    private GuiItem header(Player viewer, BackupSummary summary) {
        List<Component> lore = new ArrayList<>(ctx.texts().describe(viewer, summary));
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
                .thenCombine(ctx.backups().handouts(backup.id()), Shown::with)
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
                    // Everybody called as on the page this one was opened from.
                    draw(view, viewer, shown.backup().get().calling(backup.playerName()),
                            shown.waiting().map(order -> order.calling(backup.playerName())).orElse(null), shown.handouts());
                }));
    }

    private record Shown(Optional<BackupService.Loaded> backup, Optional<RestoreOrder> waiting, List<Handout> handouts) {

        private Shown(Optional<BackupService.Loaded> backup, Optional<RestoreOrder> waiting) {
            this(backup, waiting, List.of());
        }

        private Shown with(List<Handout> given) {
            return new Shown(backup, waiting, given);
        }
    }

    private void draw(GuiView view, Player viewer, BackupService.Loaded loaded, RestoreOrder waiting, List<Handout> handouts) {
        BackupSummary summary = loaded.summary();
        view.place(GuiLayout.HEADER_SLOT, header(viewer, summary));
        BackupContents.Part part = enderChest ? loaded.contents().enderChest() : loaded.contents().inventory();
        Items items = new Items(summary, part, handouts.stream().filter(handout -> handout.enderChest() == enderChest)
                .collect(Collectors.toMap(Handout::slot, Function.identity())));
        if (part == null) {
            view.place(GuiLayout.contentSlot(GuiLayout.contentSize() / 2), GuiItem.of(framework.icons().error(),
                    text("backups.gui.detail.unreadable"), List.of(text("backups.gui.detail.unreadable-hint"))));
        } else if (enderChest) {
            for (int slot = 0; slot < part.items().length && slot < 27; slot++) {
                item(view, viewer, GuiLayout.contentSlot(slot), items, slot);
            }
        } else {
            for (int slot = 9; slot <= 35; slot++) {
                item(view, viewer, slot, items, slot);
            }
            for (int slot = 0; slot <= 8; slot++) {
                item(view, viewer, HOTBAR_ROW + slot, items, slot);
            }
            for (Worn worn : Worn.values()) {
                worn(view, viewer, items, worn);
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

    /** The side of the backup that is shown. {@code given} are the items given out before, by slot. */
    private record Items(BackupSummary backup, BackupContents.Part part, Map<Integer, Handout> given) {
    }

    private void worn(GuiView view, Player viewer, Items items, Worn worn) {
        int slot = HELMET_SLOT + worn.ordinal();
        if (items.part().item(worn.index) != null || items.part().unreadable().contains(worn.index)) {
            item(view, viewer, slot, items, worn.index);
            return;
        }
        Component label = text("backups.gui.detail.empty." + worn.key);
        view.place(slot, worn.shape == null ? EmptySlotPlaceholder.offhand(label) : EmptySlotPlaceholder.armor(worn.shape, label));
    }

    private void item(GuiView view, Player viewer, int slot, Items items, int index) {
        ItemStack stored = items.part().item(index);
        if (stored == null) {
            if (items.part().unreadable().contains(index)) {
                view.place(slot, GuiItem.of(Material.BARRIER, text("backups.gui.detail.item-unreadable"),
                        List.of(text("backups.gui.detail.item-unreadable-hint"))));
            } else {
                // Really empty, like in the inventory this mirrors - not the black pane of unused space.
                view.getInventory().setItem(slot, null);
            }
            return;
        }
        Handout given = items.given().get(index);
        // Not greyed out like a button if a guard objects: the page is there to show the item.
        boolean mayTake = viewer.hasPermission(BackupsPermissions.TAKE.value())
                && ctx.actionExecutor().objection(GuiActions.contextFor(viewer), BackupActionIds.TAKE_ITEM, player()).isEmpty();
        List<Component> hints = new ArrayList<>();
        if (given != null) {
            hints.add(given(given));
        }
        if (mayTake) {
            hints.add(text("backups.gui.detail.take-hint", backup.playerName()));
        }
        ItemStack shown = stored.clone();
        if (!hints.isEmpty()) {
            ItemLore own = shown.getData(DataComponentTypes.LORE);
            List<Component> lore = own == null ? new ArrayList<>() : new ArrayList<>(own.lines());
            hints.forEach(hint -> lore.add(hint.decoration(TextDecoration.ITALIC, false)));
            // Not through the meta: a player's head among the items would be looked up at Mojang, see GuiItem#playerHead.
            shown.setData(DataComponentTypes.LORE, ItemLore.lore(lore));
        }
        view.place(slot, mayTake ? new GuiButton(new GuiItem(shown), BackupsPermissions.TAKE,
                click -> take(click.viewer(), items.backup(), index, stored, given)) : GuiButton.display(new GuiItem(shown)), viewer);
    }

    private Component given(Handout given) {
        String age = BackupTimes.age(given.at());
        return given.times() == 1 ? text("backups.gui.detail.given", given.by(), age)
                : text("backups.gui.detail.given-times", given.by(), age, String.valueOf(given.times()));
    }

    /** Gives the player a copy - after a question if they got it before, whatever {@code gui.confirmations} says. */
    private void take(Player viewer, BackupSummary from, int index, ItemStack stored, Handout given) {
        TakeBackupItemAction.Input input = new TakeBackupItemAction.Input(from.playerId(), from.playerName(), from.id(), enderChest, index,
                stored.translationKey(), stored.getAmount(), given, from.restores());
        if (given == null && from.restores() == 0) {
            take(viewer, input);
            return;
        }
        ConfirmationDialog.Builder question = ConfirmationDialog.ask(text("backups.gui.take-again.title", from.playerName()));
        question.line(given != null ? given(given) : text("backups.gui.warning.restored", from.restoredBy() == null ? "?" : from.restoredBy(),
                from.restoredAt() == null ? "?" : BackupTimes.age(from.restoredAt())));
        question.line(text("backups.gui.take-again.twice", from.playerName()))
                .danger(ConfirmationDialog.DangerLevel.DANGEROUS)
                .confirmLabel(text("backups.gui.take-again.confirm"))
                .open(viewer, framework, messages, confirmed -> take(confirmed.viewer(), input));
    }

    private void take(Player viewer, TakeBackupItemAction.Input input) {
        // Drawn again either way: the item is marked now, or somebody else was faster.
        GuiActions.runAndReport(ctx.actionExecutor(), ctx.scheduler(), messages, viewer, BackupActionIds.TAKE_ITEM, input, null,
                () -> this.open(viewer));
    }
}
