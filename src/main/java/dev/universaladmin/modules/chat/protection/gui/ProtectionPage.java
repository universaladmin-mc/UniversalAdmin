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
 * checked, the word list and the last violations. Whoever may only look sees
 * the same without the hints what a click does.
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
        boolean mayChange = viewer.hasPermission(ProtectionPermissions.MANAGE.value());

        List<GuiButton> rules = new ArrayList<>();
        int column = 1;
        for (ProtectionRule rule : ProtectionRule.values()) {
            boolean on = ctx.settings().get(ProtectionSettings.of(rule).enabled());
            Component name = text(on ? "chat.protection.gui.rule-on" : "chat.protection.gui.rule-off", ctx.texts().name(rule));
            List<Component> lore = lore(rule, on, active, mayChange);
            rules.add(changing(mayChange, GuiItem.of(icon(rule), name, lore), onRule(rule)));
            view.place(GuiRows.slot(1, column++),
                    changing(mayChange, GuiItem.glass(active && on ? GuiGlass.LIME : GuiGlass.RED, name, lore), onRule(rule)), viewer);
        }
        GuiRows.place(view, viewer, 0, 0, active ? GuiGlass.LIGHT_BLUE : GuiGlass.RED,
                text(active ? "chat.protection.gui.rules" : "chat.protection.gui.rules-off"), rules);

        GuiRows.place(view, viewer, 2, 0, GuiGlass.CYAN, text("chat.protection.gui.surfaces"), List.of(
                switchButton(mayChange, ProtectionSettings.COMMANDS, "command", Material.PAPER),
                switchButton(mayChange, ProtectionSettings.SIGNS, "sign", Material.OAK_SIGN),
                switchButton(mayChange, ProtectionSettings.BOOKS, "book", Material.WRITABLE_BOOK),
                switchButton(mayChange, ProtectionSettings.ANVILS, "anvil", Material.ANVIL)));

        GuiRows.place(view, viewer, 3, 0, GuiGlass.YELLOW, text("chat.protection.gui.more"), List.of(
                changing(mayChange, GuiItem.of(active ? Material.LIME_DYE : Material.GRAY_DYE, text("chat.protection.gui.main"),
                                hinted(mayChange, status(active),
                                        text(active ? "chat.protection.gui.main-hint" : "chat.protection.gui.main-off-hint"))),
                        click -> change(ctx, click.viewer(), ProtectionActions.Change.mainSwitch(!active), () -> this.open(click.viewer()))),
                new GuiButton(GuiItem.of(Material.BOOK, text("chat.protection.gui.words"),
                                List.of(text("chat.protection.gui.words-count", ctx.words().entries().size()),
                                        text(mayChange ? "chat.protection.gui.words-hint" : "chat.protection.gui.words-look"))),
                        ProtectionPermissions.VIEW, click -> click.open(new BlockedWordsPage(ctx, mayChange))),
                new GuiButton(GuiItem.of(Material.BELL, text("chat.protection.gui.violations"),
                                List.of(text("chat.protection.gui.violations-hint"))),
                        ProtectionPermissions.VIOLATIONS, click -> click.open(new ViolationListPage(ctx, null)))));
    }

    /** A button for whoever may change the rules, for everybody else only what it shows. */
    private static GuiButton changing(boolean mayChange, GuiItem item, GuiButton.ClickHandler onClick) {
        return mayChange ? new GuiButton(item, ProtectionPermissions.MANAGE, onClick) : GuiButton.display(item);
    }

    private List<Component> hinted(boolean mayChange, Component... lines) {
        List<Component> lore = new ArrayList<>(List.of(lines));
        if (mayChange) {
            lore.add(text("chat.protection.gui.click-toggle"));
        }
        return lore;
    }

    private List<Component> lore(ProtectionRule rule, boolean on, boolean active, boolean mayChange) {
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
        if (mayChange) {
            lore.add(Component.empty());
            lore.add(text("chat.protection.gui.click-toggle"));
            lore.add(text("chat.protection.gui.click-form"));
        }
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

    private GuiButton switchButton(boolean mayChange, SettingKey<Boolean> key, String surface, Material icon) {
        boolean on = ctx.settings().get(key);
        MessageKey name = MessageKey.of("chat.protection.surface." + surface);
        return changing(mayChange, GuiItem.of(icon, text(on ? "chat.protection.gui.rule-on" : "chat.protection.gui.rule-off", messages.get(name)),
                        hinted(mayChange, status(on), text("chat.protection.gui.surface-hint." + surface))),
                click -> toggle(click.viewer(), name, key));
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
