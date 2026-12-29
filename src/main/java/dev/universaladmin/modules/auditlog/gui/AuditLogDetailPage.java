package dev.universaladmin.modules.auditlog.gui;

import dev.universaladmin.action.ActorType;
import dev.universaladmin.audit.AuditEvent;
import dev.universaladmin.audit.AuditPosition;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLore;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.localization.Dates;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.settings.SettingTexts;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * Everything one {@link AuditEvent} knows: what happened, who did it and to
 * whom, when and from where, why, what it was before - and from there to
 * everything else by the same person, about the same player or in the same
 * area. Built for one event, so never in {@link dev.universaladmin.gui.GuiRegistry}.
 */
public final class AuditLogDetailPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("audit-log.detail");
    /** Under what an entry stores the server it happened on, in a network. */
    static final String SERVER = "server";

    /** Of a long value; about as much as fits below an item on a small screen. */
    private static final int MOST_LINES = 14;

    private final AuditLogGuiContext ctx;
    private final AuditEvent event;

    public AuditLogDetailPage(AuditLogGuiContext ctx, AuditEvent event) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
        this.event = event;
    }

    @Override
    protected boolean refreshable() {
        return false;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ctx.viewPermission()) && hasOneOf(viewer, ctx.detailsPermission());
    }

    @Override
    protected Component title(Player viewer) {
        return text("audit.gui.detail-title");
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        GuiRows.place(view, viewer, 0, 0, GuiGlass.LIGHT_BLUE, text("audit.gui.row.entry"), entry(viewer));
        GuiRows.place(view, viewer, 1, 0, GuiGlass.LIGHT_BLUE, text("audit.gui.row.details"), details());
        GuiRows.place(view, viewer, 2, 0, GuiGlass.PURPLE, text("audit.gui.row.more"), more(viewer));
    }

    private List<GuiButton> entry(Player viewer) {
        List<GuiButton> entry = new ArrayList<>();
        List<Component> sentence = new ArrayList<>(GuiLore.wrap(AuditTexts.sentence(messages, event).colorIfAbsent(NamedTextColor.GRAY)));
        sentence.add(Component.text(event.type().toString(), NamedTextColor.DARK_GRAY));
        entry.add(GuiButton.display(GuiItem.of(AuditIcons.material(event),
                AuditTexts.title(messages, event).colorIfAbsent(NamedTextColor.WHITE), sentence)));

        UUID actor = event.actor().type() == ActorType.PLAYER ? event.actor().playerId() : null;
        entry.add(GuiButton.display(person(viewer, actor, Material.COMMAND_BLOCK, "audit.gui.field.actor", event.actor().displayName())));
        if (event.target() != null) {
            String name = AuditValues.SETTING.equals(event.target().type())
                    ? SettingTexts.name(messages, event.target().id()) : event.target().displayName();
            entry.add(GuiButton.display(person(viewer, event.target().playerId(), Material.TARGET, "audit.gui.field.target",
                    name == null ? event.target().id() : name)));
        }
        List<Component> how = new ArrayList<>(List.of(text("audit.gui.field.source",
                messages.get(MessageKey.of("audit.gui.source." + event.source().name().toLowerCase(Locale.ROOT))))));
        Object server = event.metadata().get(SERVER);
        if (server != null) {
            how.add(text("audit.gui.on-server", server.toString()));
        }
        entry.add(GuiButton.display(GuiItem.of(Material.CLOCK, text("audit.gui.field.time", Dates.dateTime(messages, event.timestamp())), how)));
        entry.add(GuiButton.display(GuiItem.of(event.success() ? Material.LIME_DYE : Material.RED_DYE,
                text(event.success() ? "audit.gui.result.success" : "audit.gui.result.failure"))));
        return entry;
    }

    private List<GuiButton> details() {
        List<GuiButton> details = new ArrayList<>();
        if (event.reason() != null) {
            details.add(fact(Material.PAPER, "audit.gui.field.reason", event.reason()));
        }
        if (event.oldValue() != null) {
            details.add(fact(Material.GRAY_DYE, "audit.gui.field.before", AuditValues.value(messages, event, event.oldValue())));
        }
        if (event.newValue() != null) {
            details.add(fact(Material.LIGHT_BLUE_DYE, "audit.gui.field.after", AuditValues.value(messages, event, event.newValue())));
        }
        if (event.world() != null || event.position() != null) {
            details.add(fact(Material.MAP, "audit.gui.field.location", place()));
        }
        if (event.metadata().keySet().stream().anyMatch(AuditLogDetailPage::isExtra)) {
            List<Component> lore = new ArrayList<>();
            for (Map.Entry<String, Object> entry : event.metadata().entrySet()) {
                if (isExtra(entry.getKey())) {
                    lore.addAll(GuiLore.wrap(Component.text(entry.getKey() + ": " + entry.getValue(), NamedTextColor.GRAY)));
                }
            }
            details.add(GuiButton.display(GuiItem.of(Material.BOOK, text("audit.gui.field.metadata"), lore)));
        }
        if (event.correlationId() != null) {
            details.add(fact(Material.STRING, "audit.gui.field.correlation-id", event.correlationId()));
        }
        if (details.isEmpty()) {
            details.add(GuiButton.display(GuiItem.of(Material.LIGHT_GRAY_DYE, text("audit.gui.no-details"))));
        }
        return details;
    }

    /** Whether nothing else on this page shows it. */
    private static boolean isExtra(String metadataKey) {
        return !AuditTexts.isArg(metadataKey) && !metadataKey.equals(SERVER);
    }

    /** The list with one filter set - what one wants to know next. */
    private List<GuiButton> more(Player viewer) {
        List<GuiButton> more = new ArrayList<>();
        if (event.actor().type() == ActorType.PLAYER && event.actor().playerId() != null) {
            PlayerRef actor = new PlayerRef(event.actor().playerId(), event.actor().displayName());
            more.add(list(GuiItem.playerHead(viewer, actor, text("audit.gui.more.by", actor.name()),
                    List.of(text("gui.hint.open"))), AuditLogFilter.NONE.by(actor)));
        }
        UUID target = event.target() == null ? null : event.target().playerId();
        if (target != null && !target.equals(event.actor().playerId())) {
            PlayerRef player = new PlayerRef(target, event.target().displayName() == null ? "?" : event.target().displayName());
            more.add(list(GuiItem.playerHead(viewer, player, text("audit.gui.more.about", player.name()),
                    List.of(text("gui.hint.open"))), AuditLogFilter.NONE.about(player)));
        }
        if (event.module() != null) {
            more.add(list(GuiItem.of(AuditIcons.module(event.module()), text("audit.gui.more.area",
                            AuditFilterTexts.summary(messages, ctx.modules(), AuditLogFilter.NONE.in(event.module()))),
                    List.of(text("gui.hint.open"))), AuditLogFilter.NONE.in(event.module())));
        }
        return more;
    }

    private GuiButton list(GuiItem item, AuditLogFilter filter) {
        return GuiButton.of(item, click -> {
            filter.use(click.session());
            click.open(new AuditLogListPage(ctx));
        });
    }

    private String place() {
        AuditPosition position = event.position();
        String world = event.world() == null ? "" : event.world();
        return position == null ? world
                : (world + " " + String.format(Locale.ROOT, "%.0f, %.0f, %.0f", Math.floor(position.x()), Math.floor(position.y()), Math.floor(position.z()))).trim();
    }

    private GuiItem person(Player viewer, UUID player, Material otherwise, String key, String name) {
        Component label = text(key, name == null ? "?" : name);
        return player == null ? GuiItem.of(otherwise, label)
                : GuiItem.playerHead(viewer, new PlayerRef(player, name == null ? "" : name), label, List.of(Component.text(player.toString(), NamedTextColor.DARK_GRAY)));
    }

    /** A value may be a whole text, such as the one of a deleted note: in the chat if it does not fit on the screen. */
    private GuiButton fact(Material material, String key, String value) {
        List<Component> lines = GuiLore.wrap(Component.text(value.replaceAll("\\R", "\n"), NamedTextColor.WHITE));
        if (lines.size() <= MOST_LINES) {
            return GuiButton.display(GuiItem.of(material, text(key), lines));
        }
        List<Component> shown = new ArrayList<>(lines.subList(0, MOST_LINES));
        shown.add(text("audit.gui.show-all", lines.size() - MOST_LINES));
        return GuiButton.of(GuiItem.of(material, text(key), shown), click -> {
            click.close();
            click.viewer().sendMessage(Component.text(value));
        });
    }
}
