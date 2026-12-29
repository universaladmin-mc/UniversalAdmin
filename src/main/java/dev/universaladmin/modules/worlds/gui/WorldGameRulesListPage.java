package dev.universaladmin.modules.worlds.gui;

import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiSwitch;
import dev.universaladmin.gui.GuiTextInput;
import dev.universaladmin.gui.Meanwhile;
import dev.universaladmin.gui.UndoableClick;
import dev.universaladmin.modules.worlds.WorldsPermissions;
import dev.universaladmin.modules.worlds.action.GameRuleTexts;
import dev.universaladmin.modules.worlds.action.SetGameRuleInput;
import dev.universaladmin.modules.worlds.action.WorldActionIds;
import dev.universaladmin.modules.worlds.action.WorldChange;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Every gamerule {@link World#getGameRules()} currently reports, read
 * dynamically - no rule is hardcoded, so a future Minecraft version adding
 * new ones shows up here with no code change (see
 * docs/user/modules/worlds.md's "Gamerules" section). {@link
 * GameRule#getByName(String)}{@code .getType()} decides the edit widget:
 * {@code Boolean} toggles in place on click, everything else (today just
 * {@code Integer}, but this branch is what covers "weitere Typen
 * entsprechend API" without another {@code if}) opens a {@link GuiTextInput}
 * prompt. See {@code SetGameRuleAction}'s javadoc for why the string-based
 * {@code getGameRuleValue}/{@code getByName} pair is used deliberately
 * despite being flagged deprecated-for-removal on the target Paper API
 * build - the typed replacement chain is equally deprecated there, with no
 * documented alternative yet.
 */
@SuppressWarnings({"deprecation", "removal"})
public final class WorldGameRulesListPage extends AbstractListGuiPage<WorldGameRulesListPage.Rule> {

    public static final GuiPageId ID = GuiPageId.core("worlds.gamerules");

    /** @param value what the page says it is - somebody else may have changed it by the time of a click */
    record Rule(String name, String value) {
    }

    private final WorldsGuiContext ctx;
    private final String worldName;

    public WorldGameRulesListPage(WorldsGuiContext ctx, String worldName) {
        super(ID, ctx.framework(), ctx.messages(), ctx.scheduler());
        this.ctx = ctx;
        this.worldName = worldName;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, WorldsPermissions.GAMERULE);
    }

    @Override
    protected Component title(Player viewer) {
        return text("worlds.gui.gamerules.title", worldName);
    }

    @Override
    protected CompletableFuture<List<Rule>> loadItems(Player viewer) {
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            return CompletableFuture.completedFuture(List.of());
        }
        List<String> rules = Arrays.asList(world.getGameRules());
        rules.sort(GameRuleOrder.COMPARATOR);
        return CompletableFuture.completedFuture(rules.stream().map(rule -> new Rule(rule, currentValue(rule))).toList());
    }

    /** What the rule is called in the game's own settings, in the reader's language; its name for commands below. */
    @Override
    protected GuiItem render(Rule rule) {
        String ruleName = rule.name();
        String value = rule.value();
        Component technical = Component.text(ruleName, NamedTextColor.DARK_GRAY);
        if (isBoolean(ruleName)) {
            boolean on = Boolean.parseBoolean(value);
            return GuiSwitch.item(messages, on, name(ruleName),
                    List.of(text(on ? "gui.hint.switch-off" : "gui.hint.switch-on"), technical));
        }
        return GuiItem.of(Material.COMPARATOR, WorldsGuiFormat.value(name(ruleName), Component.text(value)),
                List.of(text("worlds.gui.hint.change"), technical));
    }

    private static Component name(String ruleName) {
        GameRule<?> rule = GameRule.getByName(ruleName);
        return rule == null ? Component.text(ruleName) : Component.translatable(rule.translationKey(), ruleName);
    }

    private static boolean isBoolean(String ruleName) {
        GameRule<?> rule = GameRule.getByName(ruleName);
        return rule != null && rule.getType() == Boolean.class;
    }

    @Override
    protected void onSelect(GuiClickContext context, Rule rule) {
        Player viewer = context.viewer();
        if (isBoolean(rule.name())) {
            apply(viewer, rule, String.valueOf(!Boolean.parseBoolean(rule.value())));
            return;
        }
        promptValue(viewer, rule);
    }

    private String currentValue(String ruleName) {
        World world = Bukkit.getWorld(worldName);
        String value = world != null ? world.getGameRuleValue(ruleName) : null;
        return value != null ? value : "?";
    }

    private void promptValue(Player viewer, Rule rule) {
        GuiTextInput.request(viewer, name(rule.name()), text("worlds.gui.prompt.gamerule-value"), rule.value(),
                text("worlds.gui.prompt.submit"), text("gui.cancel"),
                submitted -> apply(viewer, rule, submitted),
                () -> this.open(viewer));
    }

    /** One click changes a rule: no question before it, but the old value and the way back in the chat after it. */
    private void apply(Player viewer, Rule rule, String value) {
        String ruleName = rule.name();
        String now = currentValue(ruleName);
        if (!now.equals(rule.value())) {
            Meanwhile.changed(viewer, messages, GameRuleTexts.name(ruleName), GameRuleTexts.readable(now));
            this.open(viewer);
            return;
        }
        ctx.undoable().<SetGameRuleInput, WorldChange>run(viewer, WorldActionIds.SET_GAME_RULE,
                new SetGameRuleInput(worldName, ruleName, value),
                change -> change.oldValue() == null || change.oldValue().equals(change.newValue()) ? null
                        : new SetGameRuleInput(worldName, ruleName, change.oldValue()),
                change -> changedSince(ruleName, change.newValue()),
                () -> this.open(viewer));
    }

    private Optional<UndoableClick.Other> changedSince(String ruleName, String expected) {
        String now = currentValue(ruleName);
        return now.equals(expected) ? Optional.empty()
                : Optional.of(new UndoableClick.Other(GameRuleTexts.name(ruleName), GameRuleTexts.readable(now)));
    }
}
