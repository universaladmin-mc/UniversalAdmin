package dev.universaladmin.modules.chat.protection.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiClickType;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPage;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiSession;
import dev.universaladmin.gui.PlayerTools;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.chat.protection.ProtectionRule;
import dev.universaladmin.modules.chat.protection.ProtectionSettings;
import dev.universaladmin.modules.chat.protection.Violation;
import dev.universaladmin.status.Nicks;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * The last messages the chat protection reacted to - everybody's, by rule if
 * wanted, or one player's from their profile. A click opens the player's
 * profile.
 */
public final class ViolationListPage extends AbstractListGuiPage<Violation> {

    public static final GuiPageId ID = GuiPageId.core("chat.protection.violations");
    private static final GuiPageId PROFILE = GuiPageId.core("chat.protection.profile");
    private static final String FILTER = ID + ".rule";
    private static final int LIMIT = 500;
    private static final int WRAP = 45;
    private static final int MAX_LINES = 8;

    private final ProtectionGuiContext ctx;
    private final PlayerRef player;

    /** @param player only this player's violations, or {@code null} for everybody's */
    public ViolationListPage(ProtectionGuiContext ctx, PlayerRef player) {
        super(player == null ? ID : GuiPageId.core("chat.protection.violations-of"), ctx.framework(), ctx.messages(), ctx.scheduler());
        this.ctx = ctx;
        this.player = player;
    }

    @Override
    protected Component title(Player viewer) {
        return player == null ? text("chat.protection.gui.violations-title") : text("chat.protection.gui.violations-title-of", player.name());
    }

    @Override
    protected void renderControls(GuiRenderContext context) {
        if (player != null) {
            return;
        }
        ProtectionRule rule = filter(context.session());
        context.view().place(GuiLayout.TOOL_LEFT_1, GuiButton.of(GuiItem.of(Material.HOPPER,
                        rule == null ? text("chat.protection.gui.filter-all") : text("chat.protection.gui.filter-rule", ctx.texts().name(rule)),
                        List.of(text("chat.protection.gui.filter-hint"))),
                click -> {
                    boolean backwards = click.clickType() == GuiClickType.RIGHT || click.clickType() == GuiClickType.SHIFT_RIGHT;
                    int choices = ProtectionRule.values().length + 1;
                    int current = rule == null ? 0 : rule.ordinal() + 1;
                    int next = (current + (backwards ? choices - 1 : 1)) % choices;
                    click.session().setAttribute(FILTER, next == 0 ? "" : ProtectionRule.values()[next - 1].id());
                    this.open(click.viewer());
                }), context.viewer());
    }

    private static ProtectionRule filter(GuiSession session) {
        return session.attribute(FILTER).flatMap(id -> ProtectionRule.byId(id.toString())).orElse(null);
    }

    @Override
    protected CompletableFuture<List<Violation>> loadItems(Player viewer) {
        CompletableFuture<List<Violation>> violations = player != null
                ? ctx.violations().byPlayer(player.id(), LIMIT)
                : ctx.violations().recent(filter(ctx.framework().sessions().sessionFor(viewer.getUniqueId())), LIMIT);
        return viewer.hasPermission(Nicks.SEE_REAL_NAME.value()) ? violations
                : violations.thenApply(all -> all.stream().map(violation -> withoutRealName(violation, player)).toList());
    }

    /**
     * Who may not see real names must not learn here who is behind a nick
     * either: they see the name the player had then - or, in the list of one
     * player, the one it was opened with, as the names in it would belong
     * together.
     */
    static Violation withoutRealName(Violation violation, PlayerRef player) {
        String name = player == null ? violation.shownName() : player.name();
        return new Violation(violation.id(), violation.server(), violation.playerId(), name, name, violation.rule(), violation.surface(),
                violation.reaction(), violation.text(), violation.detail(), violation.createdAt());
    }

    @Override
    protected GuiItem emptyItem(Player viewer) {
        if (player != null) {
            return nothingHere(text("chat.protection.gui.violations-empty"), text("chat.protection.gui.violations-empty-of", player.name()));
        }
        boolean filtered = filter(ctx.framework().sessions().sessionFor(viewer.getUniqueId())) != null;
        return nothingHere(text("chat.protection.gui.violations-empty"), text(filtered ? "chat.protection.gui.violations-empty-filtered"
                : ctx.settings().get(ProtectionSettings.ENABLED) ? "chat.protection.gui.violations-empty-hint" : "chat.protection.gui.violations-empty-off"));
    }

    @Override
    protected GuiItem render(Violation violation) {
        List<Component> lore = new ArrayList<>();
        for (String line : wrapped(violation.text())) {
            lore.add(Component.text(line, NamedTextColor.WHITE));
        }
        lore.add(Component.empty());
        lore.add(text("chat.protection.gui.violation-rule", ctx.texts().name(violation.rule()), MessageService.markup(
                messages.get(MessageKey.of("chat.protection.rule." + violation.rule().id() + ".found"), violation.detail()))));
        lore.add(text("chat.protection.gui.violation-reaction",
                MessageService.markup(messages.get(MessageKey.of("chat.protection.reaction." + violation.reaction().id() + ".done")))));
        lore.add(text("chat.protection.gui.violation-surface", messages.get(MessageKey.of("chat.protection.surface." + violation.surface().id()))));
        lore.add(text("chat.protection.gui.violation-time", age(violation.createdAt())));
        if (violation.server() != null) {
            lore.add(text("chat.protection.gui.violation-server", violation.server()));
        }
        if (player == null) {
            lore.add(text("chat.protection.gui.violation-open"));
        }
        return GuiItem.of(ProtectionPage.icon(violation.rule()), Component.text(violation.playerName(), NamedTextColor.GOLD), lore);
    }

    @Override
    protected void onSelect(GuiClickContext context, Violation violation) {
        if (player != null) {
            return;
        }
        // Opened as a page of its own, so that "back" leads here again.
        ctx.services().get(PlayerTools.class).ifPresent(players -> context.open(new GuiPage() {
            @Override
            public GuiPageId id() {
                return PROFILE;
            }

            @Override
            public void open(Player viewer) {
                players.openProfile(viewer, new PlayerRef(violation.playerId(), violation.playerName()));
            }
        }));
    }

    private static String age(Instant at) {
        Duration age = Duration.between(at, Instant.now());
        return DurationParser.format(age.isNegative() ? Duration.ZERO : age.toSeconds() >= 3600 ? age.minusSeconds(age.toSeconds() % 60) : age);
    }

    /** The text in lines short enough for a tooltip; words that are too long are cut. */
    static List<String> wrapped(String text) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.strip().split("\\s+")) {
            String rest = word;
            while (!rest.isEmpty()) {
                if (!line.isEmpty() && line.length() + 1 + rest.length() > WRAP) {
                    lines.add(line.toString());
                    line.setLength(0);
                }
                String part = rest.substring(0, Math.min(WRAP, rest.length()));
                line.append(line.isEmpty() ? "" : " ").append(part);
                rest = rest.substring(part.length());
            }
        }
        lines.add(line.toString());
        return lines.size() <= MAX_LINES ? lines : List.copyOf(lines.subList(0, MAX_LINES));
    }
}
