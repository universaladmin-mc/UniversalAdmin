package dev.universaladmin.modules.backups.gui;

import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiClickType;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiSession;
import dev.universaladmin.modules.backups.BackupCause;
import dev.universaladmin.modules.backups.BackupSummary;
import dev.universaladmin.modules.backups.BackupsPermissions;
import dev.universaladmin.modules.backups.HiddenPlayers;
import dev.universaladmin.modules.backups.action.BackupActionIds;
import dev.universaladmin.player.Whereabouts;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * Backups, newest first: those of one player (from their profile), or the
 * latest of everybody (the {@code /admin} menu entry). Filtered by cause;
 * click one to look inside.
 */
public final class BackupListPage extends AbstractListGuiPage<BackupSummary> {

    public static final GuiPageId ID = GuiPageId.core("backups.home");

    private static final int LIMIT = 500;
    private static final int LIMIT_EVERYBODY = 180;
    private static final int FILTER_SLOT = GuiLayout.TOOL_LEFT_1;
    private static final int CREATE_SLOT = GuiLayout.TOOL_RIGHT_1;
    private static final int WAITING_SLOT = GuiLayout.TOOL_RIGHT_3;

    private final BackupsGuiContext ctx;
    private final PlayerRef target;

    /** The latest backups of everybody. */
    public BackupListPage(BackupsGuiContext ctx) {
        this(ctx, null);
    }

    /** Every backup of {@code target}, or the home page if {@code target} is {@code null}. */
    public BackupListPage(BackupsGuiContext ctx, PlayerRef target) {
        super(target == null ? ID : GuiPageId.core("backups.of"), ctx.framework(), ctx.messages(), ctx.scheduler());
        this.ctx = ctx;
        this.target = target;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, BackupsPermissions.VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        return target == null ? text("backups.gui.list.title") : text("backups.gui.list.title-of", target.name());
    }

    @Override
    protected void renderControls(GuiRenderContext context) {
        Player viewer = context.viewer();
        BackupCause shown = filter(context.session());
        context.view().place(FILTER_SLOT, GuiButton.of(GuiItem.of(Material.HOPPER, text("backups.gui.list.filter"), filterLines(shown)), click -> {
            boolean backwards = click.clickType() == GuiClickType.RIGHT || click.clickType() == GuiClickType.SHIFT_RIGHT;
            setFilter(click.session(), next(shown, backwards));
            click.session().setAttribute(id() + ".page", 0);
            this.open(click.viewer());
        }), viewer);
        if (target == null) {
            return;
        }
        if (Whereabouts.here(viewer, target).isPresent()) {
            context.view().place(CREATE_SLOT, new GuiButton(GuiItem.of(Material.WRITABLE_BOOK, text("backups.gui.list.create"),
                    List.of(text("backups.gui.list.create-hint", target.name()))), BackupsPermissions.CREATE,
                    click -> GuiActions.runAndReport(ctx.actionExecutor(), ctx.scheduler(), messages, click.viewer(),
                            BackupActionIds.CREATE, target, null, () -> this.open(click.viewer())))
                    .against(BackupActionIds.CREATE, ActionTarget.player(target.id(), target.name())), viewer);
        }
        ctx.restores().waitingFor(target.id()).thenAccept(order -> order.ifPresent(waiting -> ctx.scheduler().runOnMainThread(() -> {
            if (context.view().isOpenFor(viewer)) {
                context.view().place(WAITING_SLOT, WaitingRestoreButton.of(ctx, viewer, BackupTexts.readableBy(viewer, target, waiting), this), viewer);
            }
        })));
    }

    /** Every cause, the one that is shown marked. */
    private List<Component> filterLines(BackupCause shown) {
        List<Component> lines = new ArrayList<>();
        lines.add(line(text("backups.gui.list.filter-all"), shown == null));
        for (BackupCause cause : BackupCause.values()) {
            lines.add(line(ctx.texts().cause(cause), cause == shown));
        }
        lines.add(text("backups.gui.list.filter-hint"));
        return lines;
    }

    private Component line(Component label, boolean selected) {
        return text(selected ? "backups.gui.list.filter-selected" : "backups.gui.list.filter-other").append(label);
    }

    private static BackupCause next(BackupCause shown, boolean backwards) {
        BackupCause[] causes = BackupCause.values();
        int places = causes.length + 1;
        int at = shown == null ? 0 : shown.ordinal() + 1;
        int to = Math.floorMod(at + (backwards ? -1 : 1), places);
        return to == 0 ? null : causes[to - 1];
    }

    @Override
    protected CompletableFuture<List<BackupSummary>> loadItems(Player viewer) {
        BackupCause shown = filter(ctx.framework().sessions().sessionFor(viewer.getUniqueId()));
        HiddenPlayers hidden = target == null ? HiddenPlayers.from(viewer, ctx.network()) : HiddenPlayers.from(viewer, ctx.network(), target);
        return (target == null ? ctx.backups().recent(shown, LIMIT_EVERYBODY) : ctx.backups().of(target.id(), shown, LIMIT))
                .thenApply(hidden::without)
                .thenCompose(found -> ctx.scheduler().supplyOnMainThread(() ->
                        found.stream().map(backup -> BackupTexts.readableBy(viewer, target, backup)).toList()));
    }

    @Override
    protected GuiItem render(BackupSummary backup) {
        throw new UnsupportedOperationException("Not everybody may read the same names");
    }

    @Override
    protected GuiItem render(BackupSummary backup, Player viewer) {
        List<Component> lore = new ArrayList<>(ctx.texts().describe(viewer, backup));
        lore.add(text("backups.gui.list.open-hint"));
        Component cause = ctx.texts().cause(backup.cause());
        String id = String.valueOf(backup.id());
        return GuiItem.of(BackupTexts.icon(backup.cause()), target != null
                ? text("backups.gui.list.entry", id).append(cause)
                : text("backups.gui.list.entry-of", id, backup.playerName()).append(cause), lore);
    }

    @Override
    protected void onSelect(GuiClickContext context, BackupSummary backup) {
        context.open(new BackupDetailPage(ctx, backup, false));
    }

    private static BackupCause filter(GuiSession session) {
        return session.attribute(filterKey()).filter(BackupCause.class::isInstance).map(BackupCause.class::cast).orElse(null);
    }

    private static void setFilter(GuiSession session, BackupCause cause) {
        if (cause == null) {
            session.removeAttribute(filterKey());
        } else {
            session.setAttribute(filterKey(), cause);
        }
    }

    private static String filterKey() {
        return ID + ".cause";
    }
}
