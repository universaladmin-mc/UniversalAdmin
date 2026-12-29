package dev.universaladmin.modules.chat.protection.gui;

import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiClickType;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.chat.protection.ProtectionPermissions;
import dev.universaladmin.modules.chat.protection.ProtectionRule;
import dev.universaladmin.modules.chat.protection.ProtectionSettings;
import dev.universaladmin.modules.chat.protection.ProtectionTexts;
import dev.universaladmin.modules.chat.protection.action.ProtectionActions;
import dev.universaladmin.settings.SettingKey;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * {@code /admin} → Chat → Chat protection: every rule with what it reacts to
 * and what it does then, green or red below it for on or off. A left click
 * switches, a right click opens the rule's settings. Then where else is
 * checked, the word list and the last violations.
 */
public final class ProtectionPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("chat.protection");

    private final ProtectionGuiContext ctx;

    public ProtectionPage(ProtectionGuiContext ctx) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
    }

    @Override
    protected Component title(Player viewer) {
        return text("chat.protection.gui.title");
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        boolean active = ctx.settings().get(ProtectionSettings.ENABLED);

        List<GuiButton> rules = new ArrayList<>();
        int column = 1;
        for (ProtectionRule rule : ProtectionRule.values()) {
            boolean on = ctx.settings().get(ProtectionSettings.of(rule).enabled());
            Component name = text(on ? "chat.protection.gui.rule-on" : "chat.protection.gui.rule-off", ctx.texts().name(rule));
            List<Component> lore = lore(rule, on, active);
            rules.add(new GuiButton(GuiItem.of(icon(rule), name, lore), ProtectionPermissions.MANAGE, onRule(rule)));
            view.place(GuiRows.slot(1, column++), new GuiButton(GuiItem.glass(active && on ? GuiGlass.LIME : GuiGlass.RED, name, lore),
                    ProtectionPermissions.MANAGE, onRule(rule)), viewer);
        }
        GuiRows.place(view, viewer, 0, 0, active ? GuiGlass.LIGHT_BLUE : GuiGlass.RED,
                text(active ? "chat.protection.gui.rules" : "chat.protection.gui.rules-off"), rules);

        GuiRows.place(view, viewer, 2, 0, GuiGlass.CYAN, text("chat.protection.gui.surfaces"), List.of(
                switchButton(ProtectionSettings.COMMANDS, "command", Material.PAPER),
                switchButton(ProtectionSettings.SIGNS, "sign", Material.OAK_SIGN),
                switchButton(ProtectionSettings.BOOKS, "book", Material.WRITABLE_BOOK),
                switchButton(ProtectionSettings.ANVILS, "anvil", Material.ANVIL)));

        GuiRows.place(view, viewer, 3, 0, GuiGlass.YELLOW, text("chat.protection.gui.more"), List.of(
                new GuiButton(GuiItem.of(active ? Material.LIME_DYE : Material.GRAY_DYE, text("chat.protection.gui.main"),
                                List.of(status(active), text(active ? "chat.protection.gui.main-hint" : "chat.protection.gui.main-off-hint"),
                                        text("chat.protection.gui.click-toggle"))),
                        ProtectionPermissions.MANAGE,
                        click -> change(ctx, click.viewer(), ProtectionActions.Change.mainSwitch(!active), () -> this.open(click.viewer()))),
                new GuiButton(GuiItem.of(Material.BOOK, text("chat.protection.gui.words"),
                                List.of(text("chat.protection.gui.words-count", ctx.words().entries().size()), text("chat.protection.gui.words-hint"))),
                        ProtectionPermissions.MANAGE, click -> click.open(new BlockedWordsPage(ctx))),
                new GuiButton(GuiItem.of(Material.BELL, text("chat.protection.gui.violations"),
                                List.of(text("chat.protection.gui.violations-hint"))),
                        ProtectionPermissions.MANAGE, click -> click.open(new ViolationListPage(ctx, null)))));
    }

    private List<Component> lore(ProtectionRule rule, boolean on, boolean active) {
        ProtectionSettings.RuleKeys keys = ProtectionSettings.of(rule);
        List<Component> lore = new ArrayList<>();
        lore.add(active || !on ? status(on) : text("chat.protection.gui.all-off"));
        for (String line : ctx.messages().get(MessageKey.of("chat.protection.rule." + rule.id() + ".explained")).split("\n")) {
            lore.add(text("chat.protection.gui.line", MessageService.markup(line)));
        }
        lore.add(Component.empty());
        lore.add(text("chat.protection.gui.limit", MessageService.markup(ctx.texts().limit(rule))));
        lore.add(text("chat.protection.gui.reaction", MessageService.markup(ctx.texts().reaction(rule))));
        lore.add(text(ctx.settings().get(keys.notifyStaff()) ? "chat.protection.gui.notifies" : "chat.protection.gui.silent"));
        lore.add(text("chat.protection.gui.punishment", MessageService.markup(ctx.texts().punishment(rule))));
        lore.add(Component.empty());
        lore.add(text("chat.protection.gui.click-toggle"));
        lore.add(text("chat.protection.gui.click-form"));
        return lore;
    }

    private GuiButton.ClickHandler onRule(ProtectionRule rule) {
        return click -> {
            if (click.clickType() == GuiClickType.RIGHT || click.clickType() == GuiClickType.SHIFT_RIGHT) {
                new RuleForm(ctx, rule).open(click.viewer(), () -> this.open(click.viewer()));
            } else {
                toggle(click.viewer(), ProtectionTexts.nameKey(rule), ProtectionSettings.of(rule).enabled());
            }
        };
    }

    private GuiButton switchButton(SettingKey<Boolean> key, String surface, Material icon) {
        boolean on = ctx.settings().get(key);
        MessageKey name = MessageKey.of("chat.protection.surface." + surface);
        return new GuiButton(GuiItem.of(icon, text(on ? "chat.protection.gui.rule-on" : "chat.protection.gui.rule-off", messages.get(name)),
                        List.of(status(on), text("chat.protection.gui.surface-hint." + surface), text("chat.protection.gui.click-toggle"))),
                ProtectionPermissions.MANAGE, click -> toggle(click.viewer(), name, key));
    }

    private Component status(boolean on) {
        return text(on ? "chat.protection.gui.on" : "chat.protection.gui.off");
    }

    private void toggle(Player viewer, MessageKey subject, SettingKey<Boolean> key) {
        change(ctx, viewer, subject, Map.of(key, Boolean.toString(!ctx.settings().get(key))), () -> this.open(viewer));
    }

    static void change(ProtectionGuiContext ctx, Player viewer, MessageKey subject, Map<SettingKey<?>, String> values, Runnable afterwards) {
        change(ctx, viewer, new ProtectionActions.Change(subject, values), afterwards);
    }

    private static void change(ProtectionGuiContext ctx, Player viewer, ProtectionActions.Change change, Runnable afterwards) {
        GuiActions.runAndReport(ctx.actions(), ctx.scheduler(), ctx.messages(), viewer, ProtectionActions.CHANGE, change, null, afterwards);
    }

    static Material icon(ProtectionRule rule) {
        return switch (rule) {
            case ADVERTISING -> Material.FILLED_MAP;
            case WORDS -> Material.BOOK;
            case FLOOD -> Material.WATER_BUCKET;
            case REPEAT -> Material.REPEATER;
            case STRETCHED -> Material.STRING;
            case CAPS -> Material.GOAT_HORN;
        };
    }
}
