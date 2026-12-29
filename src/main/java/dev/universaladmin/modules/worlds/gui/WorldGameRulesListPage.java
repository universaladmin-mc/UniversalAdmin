package dev.universaladmin.modules.worlds.gui;

import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiSwitch;
import dev.universaladmin.gui.GuiTextInput;
import dev.universaladmin.modules.worlds.WorldsPermissions;
import dev.universaladmin.modules.worlds.action.SetGameRuleInput;
import dev.universaladmin.modules.worlds.action.WorldActionIds;
import dev.universaladmin.modules.worlds.action.WorldChange;
import java.util.Arrays;
import java.util.List;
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
public final class WorldGameRulesListPage extends AbstractListGuiPage<String> {

    public static final GuiPageId ID = GuiPageId.core("worlds.gamerules");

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
    protected CompletableFuture<List<String>> loadItems(Player viewer) {
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            return CompletableFuture.completedFuture(List.of());
        }
        List<String> rules = Arrays.asList(world.getGameRules());
        rules.sort(GameRuleOrder.COMPARATOR);
        return CompletableFuture.completedFuture(rules);
    }

    /** What the rule is called in the game's own settings, in the reader's language; its name for commands below. */
    @Override
    protected GuiItem render(String ruleName) {
        String value = currentValue(ruleName);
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
    protected void onSelect(GuiClickContext context, String ruleName) {
        Player viewer = context.viewer();
        if (isBoolean(ruleName)) {
            boolean current = Boolean.parseBoolean(currentValue(ruleName));
            apply(viewer, ruleName, String.valueOf(!current));
            return;
        }
        promptValue(viewer, ruleName);
    }

    private String currentValue(String ruleName) {
        World world = Bukkit.getWorld(worldName);
        String value = world != null ? world.getGameRuleValue(ruleName) : null;
        return value != null ? value : "?";
    }

    private void promptValue(Player viewer, String ruleName) {
        String current = currentValue(ruleName);
        GuiTextInput.request(viewer, name(ruleName), text("worlds.gui.prompt.gamerule-value"), current,
                text("worlds.gui.prompt.submit"), text("gui.cancel"),
                submitted -> apply(viewer, ruleName, submitted),
                () -> this.open(viewer));
    }

    /** One click changes a rule: no question before it, but the old value and the way back in the chat after it. */
    private void apply(Player viewer, String ruleName, String value) {
        ctx.undoable().<SetGameRuleInput, WorldChange>run(viewer, WorldActionIds.SET_GAME_RULE,
                new SetGameRuleInput(worldName, ruleName, value),
                change -> change.oldValue() == null || change.oldValue().equals(change.newValue()) ? null
                        : new SetGameRuleInput(worldName, ruleName, change.oldValue()),
                () -> this.open(viewer));
    }
}
