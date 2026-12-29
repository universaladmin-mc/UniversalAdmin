package dev.universaladmin.modules.auditlog.gui;

import dev.universaladmin.audit.AuditEvent;
import dev.universaladmin.audit.AuditSlice;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiLore;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiSession;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.localization.Dates;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * Who did what, newest first. Every page is read from the database on its
 * own, so the list goes back to the first entry there is; what
 * {@link AuditLogFilterPage} is set to stands on the button that opens it.
 *
 * <p>Not an {@link dev.universaladmin.gui.AbstractListGuiPage}: that one loads
 * the whole list and shows a part of it.
 */
public final class AuditLogListPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("audit-log.home");

    private final AuditLogGuiContext ctx;

    public AuditLogListPage(AuditLogGuiContext ctx) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ctx.viewPermission());
    }

    @Override
    protected Component title(Player viewer) {
        return text("audit.gui.title");
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        AuditLogFilter filter = AuditLogFilter.of(context.session());
        List<Long> pages = AuditLogFilter.pages(context.session());
        placeFilterButtons(view, viewer, filter);
        placeholder(view, GuiItem.of(framework.icons().loading(), text("gui.loading")));

        ctx.auditService().newest(filter.query(GuiLayout.contentSize(), ZonedDateTime.now()), pages.isEmpty() ? null : pages.getLast())
                .whenComplete((slice, error) -> ctx.scheduler().runOnMainThread(() -> {
                    if (!view.isOpenFor(viewer)) {
                        return;
                    }
                    if (error != null) {
                        placeholder(view, GuiItem.of(framework.icons().error(), text("gui.error")));
                    } else {
                        show(view, viewer, slice, filter, pages.size());
                    }
                }));
    }

    private void show(GuiView view, Player viewer, AuditSlice slice, AuditLogFilter filter, int page) {
        view.clearContentArea();
        if (slice.items().isEmpty()) {
            placeholder(view, filter.active()
                    ? nothingHere(text("audit.gui.empty-filtered"), text("audit.gui.empty-filtered-hint"))
                    : nothingHere(text("audit.gui.empty"), text("audit.gui.empty-hint")));
        }
        boolean details = viewer.hasPermission(ctx.detailsPermission().value());
        for (int i = 0; i < slice.items().size(); i++) {
            AuditEvent event = slice.items().get(i);
            GuiItem item = entry(viewer, event, details);
            if (details) {
                view.place(GuiLayout.contentSlot(i), GuiButton.of(item, click -> click.open(new AuditLogDetailPage(ctx, event))), viewer);
            } else {
                view.place(GuiLayout.contentSlot(i), item);
            }
        }
        placePaging(view, viewer, slice, page);
    }

    private GuiItem entry(Player viewer, AuditEvent event, boolean details) {
        Component title = AuditTexts.title(messages, event);
        Component name = event.success() ? title.colorIfAbsent(NamedTextColor.WHITE)
                : text("audit.gui.failed", MessageService.markup(MiniMessage.miniMessage().serialize(title)));
        List<Component> lore = new ArrayList<>(GuiLore.wrap(
                AuditTexts.sentence(messages, event).colorIfAbsent(NamedTextColor.GRAY)));
        AuditValues.change(messages, event).ifPresent(change -> lore.addAll(wrapped("audit.gui.change", change)));
        lore.add(text("audit.gui.when", Dates.dateTime(messages, event.timestamp()),
                MessageService.markup(messages.get(MessageKey.of("audit.gui.source." + event.source().name().toLowerCase(Locale.ROOT))))));
        Object server = event.metadata().get(AuditLogDetailPage.SERVER);
        if (server != null) {
            lore.add(text("audit.gui.on-server", server.toString()));
        }
        if (details) {
            lore.add(text("gui.hint.open"));
        }
        return AuditIcons.item(viewer, event, name, lore);
    }

    private void placeFilterButtons(GuiView view, Player viewer, AuditLogFilter filter) {
        List<Component> lore = new ArrayList<>();
        AuditFilterTexts.parts(messages, ctx.modules(), filter).forEach(part -> lore.add(text("audit.gui.filter.part", part)));
        lore.add(text(filter.active() ? "audit.gui.filter.open-hint-active" : "audit.gui.filter.open-hint"));
        view.place(GuiLayout.TOOL_LEFT_1, GuiButton.of(GuiItem.of(Material.HOPPER, filter.active()
                        ? text("audit.gui.filter.active", AuditFilterTexts.summary(messages, ctx.modules(), filter))
                        : text("audit.gui.filter.open"), lore).glint(filter.active()),
                click -> click.open(new AuditLogFilterPage(ctx))), viewer);
        GuiButton clear = GuiButton.of(GuiItem.of(Material.BARRIER, text("audit.gui.filter.clear")), click -> {
            AuditLogFilter.NONE.use(click.session());
            this.open(click.viewer());
        });
        view.place(GuiLayout.TOOL_LEFT_2, filter.active() ? clear : clear.unavailable(text("gui.filter.not-set")), viewer);
    }

    /** @param page counted from 0; how many there are is not known, see {@link AuditSlice} */
    private void placePaging(GuiView view, Player viewer, AuditSlice slice, int page) {
        if (page > 0) {
            view.place(GuiLayout.PREVIOUS_PAGE_SLOT, turn(framework.icons().previousPage(), "gui.previous-page", AuditLogFilter::previousPage), viewer);
        } else {
            view.clear(GuiLayout.PREVIOUS_PAGE_SLOT);
        }
        view.place(GuiLayout.PAGE_INDICATOR_SLOT, GuiItem.of(framework.icons().pageIndicator(), text("audit.gui.page", page + 1)));
        if (slice.more()) {
            view.place(GuiLayout.NEXT_PAGE_SLOT, turn(framework.icons().nextPage(), "gui.next-page",
                    session -> AuditLogFilter.nextPage(session, slice.oldestId())), viewer);
        } else {
            view.clear(GuiLayout.NEXT_PAGE_SLOT);
        }
    }

    private GuiButton turn(Material icon, String label, Consumer<GuiSession> to) {
        return GuiButton.of(GuiItem.of(icon, text(label)), click -> {
            to.accept(click.session());
            this.open(click.viewer());
        });
    }

    private void placeholder(GuiView view, GuiItem item) {
        view.clearContentArea();
        view.place(GuiLayout.CENTER_SLOT, item);
    }
}
