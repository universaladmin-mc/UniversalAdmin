package dev.universaladmin.modules.moderation.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.PlayerChoice;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.modules.moderation.gui.PunishmentFilter.Kind;
import dev.universaladmin.modules.moderation.gui.PunishmentFilter.Standing;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * What a {@link PunishmentListPage} shows: a row each for whose punishments,
 * by whom, which kind and whether they are still in force. A click leads back
 * to the list, which then shows it; the parts add up.
 */
final class PunishmentFilterPage extends AbstractGuiPage {

    private static final GuiPageId ID = GuiPageId.core("moderation.list.filter");
    private static final String TEXTS = "moderation.gui.list.filter.";

    private final ModerationGuiContext ctx;
    private final PunishmentListPage list;

    PunishmentFilterPage(ModerationGuiContext ctx, PunishmentListPage list) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
        this.list = list;
    }

    @Override
    protected boolean refreshable() {
        return false;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ModerationPermissions.VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        return text(TEXTS + "page-title");
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        PunishmentFilter filter = list.filter();
        PlayerChoice players = new PlayerChoice(framework, messages, ctx.scheduler(), ctx.services());

        GuiRows.place(view, viewer, 0, 0, GuiGlass.LIGHT_BLUE, text("moderation.gui.list.filter.row.player"),
                players.buttons(viewer, filter.player(), TEXTS + "player", this::open, (click, player) -> show(click, filter.about(player))));

        List<GuiButton> staff = players.buttons(viewer, filter.staff(), TEXTS + "staff", this::open, (click, player) -> show(click, filter.by(player)));
        staff.add(2, GuiButton.of(GuiItem.playerHead(viewer, text(TEXTS + "myself"), List.of()),
                click -> show(click, filter.by(new PlayerRef(viewer.getUniqueId(), viewer.getName())))));
        GuiRows.place(view, viewer, 1, 0, GuiGlass.LIGHT_BLUE, text("moderation.gui.list.filter.row.staff"), staff);

        List<GuiButton> kinds = new ArrayList<>();
        for (Kind kind : Kind.values()) {
            kinds.add(choice(icon(kind), text(TEXTS + "kind." + key(kind)), filter.kind() == kind, filter.of(kind)));
        }
        GuiRows.place(view, viewer, 2, 0, GuiGlass.RED, text("moderation.gui.list.filter.row.kind"), kinds);

        List<GuiButton> standings = new ArrayList<>();
        for (Standing standing : Standing.values()) {
            standings.add(choice(icon(standing), text(TEXTS + "standing." + key(standing)), filter.standing() == standing, filter.standing(standing)));
        }
        GuiRows.place(view, viewer, 3, 0, GuiGlass.YELLOW, text("moderation.gui.list.filter.row.standing"), standings);
    }

    private GuiButton choice(Material icon, Component name, boolean chosen, PunishmentFilter next) {
        return GuiButton.of(GuiItem.of(icon, name, chosen ? List.of(text(TEXTS + "chosen")) : List.of()).glint(chosen), click -> show(click, next));
    }

    /** Back to the list, at its beginning. */
    private void show(GuiClickContext click, PunishmentFilter filter) {
        list.use(filter);
        click.back();
    }

    /** What is set, one sentence part each and without markup; what is searched for has a button of its own. */
    static List<String> parts(MessageService messages, PunishmentFilter filter) {
        List<String> parts = new ArrayList<>();
        if (filter.kind() != Kind.ALL) {
            parts.add(plain(messages, TEXTS + "kind." + key(filter.kind())));
        }
        if (filter.player() != null) {
            parts.add(plain(messages, TEXTS + "part.player", filter.player().name()));
        }
        if (filter.staff() != null) {
            parts.add(plain(messages, TEXTS + "part.staff", filter.staff().name()));
        }
        if (filter.standing() != Standing.ANY) {
            parts.add(plain(messages, TEXTS + "part." + key(filter.standing())));
        }
        return parts;
    }

    private static String plain(MessageService messages, String key, Object... args) {
        return PlainTextComponentSerializer.plainText().serialize(ComponentMessages.render(messages.get(MessageKey.of(key), args)));
    }

    private static Material icon(Kind kind) {
        return switch (kind) {
            case ALL -> Material.BOOKSHELF;
            case WARNINGS -> PunishKind.WARN.material();
            case MUTES -> PunishKind.MUTE.material();
            case KICKS -> PunishKind.KICK.material();
            case BANS -> PunishKind.BAN.material();
            case FREEZES -> PunishKind.FREEZE.material();
        };
    }

    private static Material icon(Standing standing) {
        return switch (standing) {
            case ANY -> Material.CLOCK;
            case IN_FORCE -> Material.REDSTONE_TORCH;
            case OVER -> Material.GRAY_DYE;
        };
    }

    private static String key(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
