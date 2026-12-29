package dev.universaladmin.modules.auditlog.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiSwitch;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.PlayerChoice;
import dev.universaladmin.gui.SelectionDialog;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * What the audit log shows: a row each for who did it, whom it was done to,
 * what it was about and when. A click leads back to the list, which then
 * shows it; the parts add up. Never registered in {@code GuiRegistry}, only
 * {@link AuditLogListPage} opens it.
 */
public final class AuditLogFilterPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("audit-log.filter");

    private final AuditLogGuiContext ctx;

    public AuditLogFilterPage(AuditLogGuiContext ctx) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
    }

    @Override
    protected boolean refreshable() {
        return false;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ctx.viewPermission());
    }

    @Override
    protected Component title(Player viewer) {
        return text("audit.gui.filter.page-title");
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        AuditLogFilter filter = AuditLogFilter.of(context.session());

        PlayerChoice players = new PlayerChoice(framework, messages, ctx.scheduler(), ctx.services());

        List<GuiButton> who = players.buttons(viewer, filter.who(), "audit.gui.filter.who", this::open, (click, player) -> show(click, filter.by(player)));
        who.add(2, GuiButton.of(GuiItem.playerHead(viewer, text("audit.gui.filter.myself"), List.of()),
                click -> show(click, filter.by(new PlayerRef(viewer.getUniqueId(), viewer.getName())))));
        GuiRows.place(view, viewer, 0, 0, GuiGlass.LIGHT_BLUE, text("audit.gui.filter.row.who"), who);
        GuiRows.place(view, viewer, 1, 0, GuiGlass.LIGHT_BLUE, text("audit.gui.filter.row.whom"),
                players.buttons(viewer, filter.whom(), "audit.gui.filter.whom", this::open, (click, player) -> show(click, filter.about(player))));

        GuiRows.place(view, viewer, 2, 0, GuiGlass.PURPLE, text("audit.gui.filter.row.what"), List.of(
                GuiButton.of(GuiItem.of(filter.module() == null ? Material.CHEST : AuditIcons.module(filter.module()),
                        filter.module() == null ? text("audit.gui.filter.area-all")
                                : AuditModules.name(messages, ctx.modules(), filter.module()),
                        List.of(text("gui.hint.choose"))).glint(filter.module() != null), click -> pickModule(click, filter)),
                all(filter.module() != null, filter.in(null)),
                GuiButton.of(GuiSwitch.item(messages, filter.failuresOnly(), text("audit.gui.filter.only-failures"),
                        wrapped("audit.gui.filter.only-failures-hint")), click -> show(click, filter.onlyFailures(!filter.failuresOnly())))));

        List<GuiButton> when = new ArrayList<>();
        for (AuditLogFilter.Period period : new AuditLogFilter.Period[] {AuditLogFilter.Period.TODAY, AuditLogFilter.Period.YESTERDAY,
                AuditLogFilter.Period.WEEK, AuditLogFilter.Period.ALL}) {
            when.add(GuiButton.of(GuiItem.of(Material.CLOCK, text("audit.gui.filter.time." + period.name().toLowerCase(Locale.ROOT)))
                    .glint(filter.period() == period), click -> show(click, filter.during(period))));
        }
        GuiRows.place(view, viewer, 3, 0, GuiGlass.YELLOW, text("audit.gui.filter.row.when"), when);
    }

    private GuiButton all(boolean set, AuditLogFilter without) {
        GuiButton button = GuiButton.of(GuiItem.of(Material.BARRIER, text("gui.filter.everything")), click -> show(click, without));
        return set ? button : button.unavailable(text("gui.filter.not-set"));
    }

    /** Back to the list, at its beginning. */
    private static void show(GuiClickContext click, AuditLogFilter filter) {
        filter.use(click.session());
        click.back();
    }

    private void pickModule(GuiClickContext click, AuditLogFilter filter) {
        SelectionDialog.open(click.viewer(), framework, messages, ctx.scheduler(),
                text("audit.gui.filter.area-title"), AuditModules.all(ctx.actions()),
                module -> GuiItem.of(AuditIcons.module(module), AuditModules.name(messages, ctx.modules(), module)).glint(module.equals(filter.module())),
                (choice, module) -> show(choice, filter.in(module)));
    }
}
