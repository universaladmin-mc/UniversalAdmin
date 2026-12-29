package dev.universaladmin.modules.chat.protection.gui;

import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiSwitch;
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
 * {@code /admin} → Chat → Chat protection: the main switch, the word list,
 * the last violations and a text to try; then every rule with what it reacts to and what it does
 * then - a click opens its settings, the dye below it switches it on or off;
 * and where else is checked. Whoever may only look sees the same without the
 * hints what a click does.
 */
public final class ProtectionPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("chat.protection");

    private final ProtectionGuiContext ctx;

    public ProtectionPage(ProtectionGuiContext ctx) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ProtectionPermissions.VIEW, ProtectionPermissions.MANAGE);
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

        List<Component> main = switchLore(mayChange, active, wrapped(active ? "chat.protection.gui.main-hint" : "chat.protection.gui.main-off-hint"));
        GuiRows.place(view, viewer, 0, 0, GuiGlass.YELLOW, text("chat.protection.gui.title"), List.of(
                changing(mayChange, GuiSwitch.item(messages, active, text("chat.protection.gui.main"), main),
                        click -> change(ctx, click.viewer(), ProtectionActions.Change.mainSwitch(!active), () -> this.open(click.viewer()))),
                new GuiButton(GuiItem.of(Material.BOOK, text("chat.protection.gui.words-with-count", ctx.words().entries().size()),
                                List.of(text(mayChange ? "chat.protection.gui.words-hint" : "gui.hint.open"))),
                        ProtectionPermissions.VIEW, click -> click.open(new BlockedWordsPage(ctx, mayChange))),
                new GuiButton(GuiItem.of(Material.BELL, text("chat.protection.gui.violations"),
                                List.of(text("chat.protection.gui.violations-hint"), text("gui.hint.open"))),
                        ProtectionPermissions.VIOLATIONS, click -> click.open(new ViolationListPage(ctx, null))),
                new GuiButton(GuiItem.of(Material.SPYGLASS, text("chat.protection.gui.try"), wrapped("chat.protection.gui.try-hint")),
                        ProtectionPermissions.VIEW, click -> new TrialForm(ctx, click.viewer(), () -> this.open(click.viewer())).open())));

        List<GuiButton> rules = new ArrayList<>();
        int column = 1;
        for (ProtectionRule rule : ProtectionRule.values()) {
            boolean on = ctx.settings().get(ProtectionSettings.of(rule).enabled());
            Component label = text("chat.protection.gui.rule", ctx.texts().name(rule));
            rules.add(changing(mayChange, GuiItem.of(icon(rule), GuiSwitch.name(messages, on, label), lore(rule, active, mayChange)),
                    click -> new RuleForm(ctx, rule).open(click.viewer(), () -> this.open(click.viewer()))));
            view.place(GuiRows.slot(2, column++), switchButton(mayChange, ProtectionSettings.of(rule).enabled(), ProtectionTexts.nameKey(rule),
                    active ? List.of() : List.of(text("chat.protection.gui.all-off"))), viewer);
        }
        GuiRows.place(view, viewer, 1, 0, GuiGlass.LIGHT_BLUE, text("chat.protection.gui.rules"), rules);

        GuiRows.place(view, viewer, 3, 0, GuiGlass.CYAN, text("chat.protection.gui.surfaces"), List.of(
                surface(mayChange, ProtectionSettings.COMMANDS, "command", Material.PAPER),
                surface(mayChange, ProtectionSettings.SIGNS, "sign", Material.OAK_SIGN),
                surface(mayChange, ProtectionSettings.BOOKS, "book", Material.WRITABLE_BOOK),
                surface(mayChange, ProtectionSettings.ANVILS, "anvil", Material.ANVIL)));
    }

    /** A button for whoever may change the rules, for everybody else only what it shows. */
    private static GuiButton changing(boolean mayChange, GuiItem item, GuiButton.ClickHandler onClick) {
        return mayChange ? new GuiButton(item, ProtectionPermissions.MANAGE, onClick) : GuiButton.display(item);
    }

    /** {@code lore} with what a click does, for whoever may click. */
    private List<Component> switchLore(boolean mayChange, boolean on, List<Component> lore) {
        List<Component> lines = new ArrayList<>(lore);
        if (mayChange) {
            lines.add(text(on ? "gui.hint.switch-off" : "gui.hint.switch-on"));
        }
        return lines;
    }

    /** What the rule reacts to, and what happens then. */
    private List<Component> lore(ProtectionRule rule, boolean active, boolean mayChange) {
        ProtectionSettings.RuleKeys keys = ProtectionSettings.of(rule);
        List<Component> lore = new ArrayList<>();
        for (String line : ctx.messages().get(MessageKey.of("chat.protection.rule." + rule.id() + ".explained")).split("\n")) {
            lore.add(text("chat.protection.gui.line", MessageService.markup(line)));
        }
        lore.add(Component.empty());
        lore.add(text("chat.protection.gui.limit", MessageService.markup(ctx.texts().limit(rule))));
        lore.add(text("chat.protection.gui.reaction", MessageService.markup(ctx.texts().reaction(rule))));
        lore.add(text(ctx.settings().get(keys.notifyStaff()) ? "chat.protection.gui.notifies" : "chat.protection.gui.silent"));
        lore.add(text("chat.protection.gui.punishment", MessageService.markup(ctx.texts().punishment(rule))));
        if (!active || mayChange) {
            lore.add(Component.empty());
        }
        if (!active) {
            lore.add(text("chat.protection.gui.all-off"));
        }
        if (mayChange) {
            lore.add(text("gui.hint.change"));
        }
        return lore;
    }

    private GuiButton surface(boolean mayChange, SettingKey<Boolean> key, String surface, Material icon) {
        MessageKey name = MessageKey.of("chat.protection.surface." + surface);
        boolean on = ctx.settings().get(key);
        return changing(mayChange, GuiSwitch.item(messages, icon, on, text("chat.protection.gui.rule", messages.get(name)),
                switchLore(mayChange, on, List.of(text("chat.protection.gui.surface-hint." + surface)))),
                click -> set(click.viewer(), name, key, !on));
    }

    private GuiButton switchButton(boolean mayChange, SettingKey<Boolean> key, MessageKey name, List<Component> before) {
        boolean on = ctx.settings().get(key);
        return changing(mayChange, GuiSwitch.item(messages, on, text("chat.protection.gui.rule", messages.get(name)), switchLore(mayChange, on, before)),
                click -> set(click.viewer(), name, key, !on));
    }

    /** @param on what the button said it does - not the opposite of what it is by now, if somebody else was faster */
    private void set(Player viewer, MessageKey subject, SettingKey<Boolean> key, boolean on) {
        change(ctx, viewer, subject, Map.of(key, Boolean.toString(on)), () -> this.open(viewer));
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
