package dev.universaladmin.modules.players.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPage;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiSwitch;
import dev.universaladmin.gui.GuiTextInput;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.Meanwhile;
import dev.universaladmin.gui.SelectionDialog;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.players.PlayerPermissions;
import dev.universaladmin.modules.players.action.PlayerActionIds;
import dev.universaladmin.modules.players.action.PlayerTargetInput;
import dev.universaladmin.modules.players.action.SetDoubleValueInput;
import dev.universaladmin.modules.players.action.SetFloatValueInput;
import dev.universaladmin.modules.players.action.SetGamemodeInput;
import dev.universaladmin.modules.players.action.SetIntValueInput;
import dev.universaladmin.modules.players.action.TeleportInput;
import dev.universaladmin.modules.players.action.TeleportKind;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.player.Whereabouts;
import dev.universaladmin.status.PlayerStatus;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;

/**
 * The consolidated "PLAYER ACTIONS" hub: teleport (6), gamemode (4),
 * numeric sets (4, each via {@link GuiTextInput}), toggles (3), speeds (2,
 * via {@link GuiTextInput}), heal/feed/extinguish (3) - 22 buttons in one
 * 36-slot content area, each independently permission-gated (hidden, not
 * disabled, when the viewer lacks that specific node - see {@code
 * PlayerPermissions}; greyed out if the player has a higher rank or is not
 * on this server). Every button calls {@link
 * dev.universaladmin.action.ActionExecutor#execute}; nothing here mutates a
 * player directly.
 */
public final class PlayerActionsPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("players.actions");

    /** The Moderation module's - known here by its name only. */
    private static final PermissionNode VANISH = PermissionNode.core("moderation.vanish");

    private final PlayerGuiContext ctx;
    private final UUID targetId;
    private final String targetName;
    /** What is shown again after a click: this page, or the profile that borrowed its buttons. */
    private final GuiPage returnTo;

    public PlayerActionsPage(PlayerGuiContext ctx, UUID targetId, String targetName) {
        this(ctx, targetId, targetName, null);
    }

    PlayerActionsPage(PlayerGuiContext ctx, UUID targetId, String targetName, GuiPage returnTo) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
        this.targetId = targetId;
        this.targetName = targetName;
        this.returnTo = returnTo;
    }

    /** The player by the name this page was opened with. */
    private PlayerRef asked() {
        return new PlayerRef(targetId, targetName);
    }

    @Override
    protected boolean refreshable() {
        return false;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, PlayerPermissions.VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        return text("players.gui.actions.title", targetName);
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        Player target = Whereabouts.here(viewer, asked()).orElse(null);
        List<GuiButton> buttons = new ArrayList<>();

        buttons.add(heal());
        buttons.add(feed());
        buttons.add(button(Material.WATER_BUCKET, "players.gui.actions.extinguish", PlayerPermissions.EXTINGUISH, PlayerActionIds.EXTINGUISH,
                clickCtx -> runAction(clickCtx.viewer(), PlayerActionIds.EXTINGUISH, new PlayerTargetInput(targetId))));

        buttons.add(goThere(viewer));
        buttons.add(bring());
        buttons.add(button(Material.ENDER_EYE, "players.gui.actions.teleport-to-other", PlayerPermissions.TELEPORT, PlayerActionIds.TELEPORT,
                clickCtx -> promptPlayerToPlayer(clickCtx.viewer())));
        buttons.add(button(Material.COMPASS, "players.gui.actions.world-spawn", PlayerPermissions.TELEPORT, PlayerActionIds.TELEPORT,
                clickCtx -> runAction(clickCtx.viewer(), PlayerActionIds.TELEPORT, TeleportInput.of(TeleportKind.WORLD_SPAWN, targetId))));
        buttons.add(button(Material.RED_BED, "players.gui.actions.bed", PlayerPermissions.TELEPORT, PlayerActionIds.TELEPORT,
                clickCtx -> runAction(clickCtx.viewer(), PlayerActionIds.TELEPORT, TeleportInput.of(TeleportKind.BED_RESPAWN, targetId))));
        buttons.add(button(Material.MAP, "players.gui.actions.coordinates", PlayerPermissions.TELEPORT, PlayerActionIds.TELEPORT,
                clickCtx -> promptCoordinates(clickCtx.viewer())));

        buttons.add(gamemodeButton(Material.GRASS_BLOCK, GameMode.SURVIVAL));
        buttons.add(gamemodeButton(Material.DIAMOND_PICKAXE, GameMode.CREATIVE));
        buttons.add(gamemodeButton(Material.MAP, GameMode.ADVENTURE));
        buttons.add(gamemodeButton(Material.ENDER_EYE, GameMode.SPECTATOR));

        buttons.add(button(Material.REDSTONE, "players.gui.actions.set-health", PlayerPermissions.SET_HEALTH, PlayerActionIds.SET_HEALTH,
                clickCtx -> promptSlider(clickCtx.viewer(), "players.gui.actions.prompt-health", 0, maxHealth(clickCtx.viewer()), 0.5f,
                        current(clickCtx.viewer(), p -> (float) p.getHealth(), 20),
                        v -> runAction(clickCtx.viewer(), PlayerActionIds.SET_HEALTH, new SetDoubleValueInput(targetId, v)))));
        buttons.add(button(Material.BREAD, "players.gui.actions.set-food", PlayerPermissions.SET_FOOD, PlayerActionIds.SET_FOOD,
                clickCtx -> promptSlider(clickCtx.viewer(), "players.gui.actions.prompt-food", 0, 20, 1,
                        current(clickCtx.viewer(), p -> (float) p.getFoodLevel(), 20),
                        v -> runAction(clickCtx.viewer(), PlayerActionIds.SET_FOOD, new SetIntValueInput(targetId, (int) Math.round(v))))));
        buttons.add(button(Material.EXPERIENCE_BOTTLE, "players.gui.actions.set-xp", PlayerPermissions.SET_XP, PlayerActionIds.SET_XP,
                clickCtx -> promptSlider(clickCtx.viewer(), "players.gui.actions.prompt-xp", 0, 100, 1,
                        current(clickCtx.viewer(), p -> p.getExp() * 100, 0),
                        v -> runAction(clickCtx.viewer(), PlayerActionIds.SET_XP, new SetFloatValueInput(targetId, (float) (v / 100.0))))));
        buttons.add(button(Material.ENCHANTED_BOOK, "players.gui.actions.set-level", PlayerPermissions.SET_LEVEL, PlayerActionIds.SET_LEVEL,
                clickCtx -> promptWholeNumber(clickCtx.viewer(), "players.gui.actions.prompt-level",
                        Whereabouts.here(clickCtx.viewer(), asked()).map(p -> Integer.toString(p.getLevel())).orElse(""),
                        v -> runAction(clickCtx.viewer(), PlayerActionIds.SET_LEVEL, new SetIntValueInput(targetId, v)))));

        buttons.add(fly(target));
        buttons.add(button(Material.SUGAR, "players.gui.actions.fly-speed", PlayerPermissions.FLY_SPEED, PlayerActionIds.FLY_SPEED,
                clickCtx -> promptSlider(clickCtx.viewer(), "players.gui.actions.prompt-fly-speed", -1, 1, 0.05f,
                        current(clickCtx.viewer(), p -> p.getFlySpeed(), 0.1f),
                        v -> runAction(clickCtx.viewer(), PlayerActionIds.FLY_SPEED, new SetFloatValueInput(targetId, (float) v)))));
        buttons.add(button(Material.SUGAR, "players.gui.actions.walk-speed", PlayerPermissions.WALK_SPEED, PlayerActionIds.WALK_SPEED,
                clickCtx -> promptSlider(clickCtx.viewer(), "players.gui.actions.prompt-walk-speed", -1, 1, 0.05f,
                        current(clickCtx.viewer(), p -> p.getWalkSpeed(), 0.2f),
                        v -> runAction(clickCtx.viewer(), PlayerActionIds.WALK_SPEED, new SetFloatValueInput(targetId, (float) v)))));

        buttons.add(toggleButton(Material.GLOWSTONE_DUST, "players.gui.actions.toggle-glow", PlayerPermissions.GLOW, PlayerActionIds.GLOW_TOGGLE,
                target, Player::isGlowing));
        buttons.add(toggleButton(Material.FEATHER, "players.gui.actions.toggle-gravity", PlayerPermissions.GRAVITY, PlayerActionIds.GRAVITY_TOGGLE,
                target, Player::hasGravity));
        buttons.add(toggleButton(Material.IRON_BARS, "players.gui.actions.toggle-collision", PlayerPermissions.COLLISION, PlayerActionIds.COLLISION_TOGGLE,
                target, Player::isCollidable));

        int slot = GuiLayout.CONTENT_START_SLOT;
        for (GuiButton button : buttons) {
            view.place(slot++, target != null ? button : button.unavailable(text("players.gui.unavailable.not-here")), viewer);
        }
    }

    /** To the player. Says that they see the viewer coming, where that is not what a viewer who can vanish may expect. */
    GuiButton goThere(Player viewer) {
        boolean seen = viewer.hasPermission(VANISH.value()) && ctx.services().get(PlayerStatus.class)
                .filter(status -> !status.vanished(viewer.getUniqueId())).isPresent();
        return new GuiButton(GuiItem.of(Material.ENDER_PEARL, text("players.gui.actions.teleport-to-player"),
                List.of(text(seen ? "players.gui.actions.you-are-visible" : "players.gui.actions.teleport-to-player-lore"))), PlayerPermissions.TELEPORT,
                clickCtx -> runAction(clickCtx.viewer(), PlayerActionIds.TELEPORT, TeleportInput.of(TeleportKind.ADMIN_TO_PLAYER, targetId)));
    }

    GuiButton bring() {
        return button(Material.FISHING_ROD, "players.gui.actions.bring", PlayerPermissions.TELEPORT, PlayerActionIds.TELEPORT,
                clickCtx -> runAction(clickCtx.viewer(), PlayerActionIds.TELEPORT, TeleportInput.of(TeleportKind.BRING_TO_ADMIN, targetId)));
    }

    GuiButton heal() {
        return button(Material.GOLDEN_APPLE, "players.gui.actions.heal", PlayerPermissions.HEAL, PlayerActionIds.HEAL,
                clickCtx -> runAction(clickCtx.viewer(), PlayerActionIds.HEAL, new PlayerTargetInput(targetId)));
    }

    GuiButton feed() {
        return button(Material.COOKED_BEEF, "players.gui.actions.feed", PlayerPermissions.FEED, PlayerActionIds.FEED,
                clickCtx -> runAction(clickCtx.viewer(), PlayerActionIds.FEED, new PlayerTargetInput(targetId)));
    }

    /** @param target {@code null} if they are not on this server */
    GuiButton fly(Player target) {
        return toggleButton(Material.FEATHER, "players.gui.actions.toggle-fly", PlayerPermissions.FLY_TOGGLE, PlayerActionIds.FLY_TOGGLE,
                target, Player::getAllowFlight);
    }

    private GuiButton gamemodeButton(Material material, GameMode gamemode) {
        return button(material, "players.gui.actions.gamemode-" + gamemode.name().toLowerCase(Locale.ROOT),
                PlayerPermissions.GAMEMODE, PlayerActionIds.GAMEMODE,
                clickCtx -> runAction(clickCtx.viewer(), PlayerActionIds.GAMEMODE, new SetGamemodeInput(targetId, gamemode)));
    }

    /**
     * Leads to {@code action} being done to the player - greyed out for somebody who may not. What a click
     * does is said below its name, from {@code labelKey + "-lore"}.
     */
    private GuiButton button(Material material, String labelKey, PermissionNode permission, ActionId action, GuiButton.ClickHandler handler) {
        return button(GuiItem.of(material, text(labelKey), List.of(text(labelKey + "-lore"))), permission, action, handler);
    }

    private GuiButton button(GuiItem item, PermissionNode permission, ActionId action, GuiButton.ClickHandler handler) {
        return new GuiButton(item, permission, handler).against(action, ActionTarget.player(targetId, targetName));
    }

    /**
     * Like {@link #button}, with how it is right now in its name. The action turns it around, so it only runs
     * while the player still is as the button says.
     *
     * @param target {@code null} if they are not on this server
     */
    private GuiButton toggleButton(Material material, String labelKey, PermissionNode permission, ActionId action, Player target,
            Predicate<Player> state) {
        boolean on = target != null && state.test(target);
        return button(GuiSwitch.item(messages, material, on, text(labelKey), List.of(text(on ? "gui.hint.switch-off" : "gui.hint.switch-on"))),
                permission, action, click -> {
                    Player player = Whereabouts.here(click.viewer(), asked()).orElse(null);
                    if (player != null && state.test(player) != on) {
                        Meanwhile.changed(click.viewer(), messages, MessageKey.of(labelKey), Meanwhile.state(!on));
                        afterwards(click.viewer());
                    } else {
                        runAction(click.viewer(), action, new PlayerTargetInput(targetId));
                    }
                });
    }

    private void afterwards(Player viewer) {
        (returnTo != null ? returnTo : this).open(viewer);
    }

    private void promptPlayerToPlayer(Player viewer) {
        List<Player> onlinePlayers = new ArrayList<>(Bukkit.getOnlinePlayers());
        onlinePlayers.removeIf(player -> player.getUniqueId().equals(targetId) || !player.equals(viewer) && !viewer.canSee(player));
        onlinePlayers.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
        SelectionDialog.open(viewer, framework, messages, ctx.scheduler(), text("players.gui.actions.select-reference"),
                onlinePlayers,
                p -> GuiItem.playerHead(p, Component.text(p.getName()), List.of()),
                (clickCtx, chosen) -> runAction(viewer, PlayerActionIds.TELEPORT, TeleportInput.toPlayer(targetId, chosen.getUniqueId())));
    }

    /**
     * x, y and z as fields and the world from a list (ADR 0023), filled in
     * with where the player is now - or the viewer, if the player is not here.
     */
    private void promptCoordinates(Player viewer) {
        Player target = Whereabouts.here(viewer, asked()).orElse(null);
        Location from = target != null ? target.getLocation() : viewer.getLocation();
        List<GuiForm.Option> worlds = Bukkit.getWorlds().stream()
                .map(world -> new GuiForm.Option(world.getName(), Component.text(world.getName())))
                .toList();
        GuiForm.builder(text("players.gui.actions.title", targetName))
                .choice("world", text("players.gui.actions.prompt-world"), worlds, from.getWorld().getName())
                .text("x", text("players.gui.actions.prompt-x"), "%.1f".formatted(from.getX()), 16)
                .text("y", text("players.gui.actions.prompt-y"), "%.1f".formatted(from.getY()), 16)
                .text("z", text("players.gui.actions.prompt-z"), "%.1f".formatted(from.getZ()), 16)
                .open(viewer, text("gui.confirm"), text("gui.cancel"), response -> {
                    try {
                        runAction(viewer, PlayerActionIds.TELEPORT, TeleportInput.toCoordinates(targetId, response.choice("world"),
                                coordinate(response.text("x")), coordinate(response.text("y")), coordinate(response.text("z"))));
                    } catch (NumberFormatException e) {
                        viewer.sendMessage(text("command.error.invalid-number",
                                String.join(" ", response.text("x"), response.text("y"), response.text("z"))));
                        this.open(viewer);
                    }
                }, () -> this.open(viewer));
    }

    /** A coordinate as typed - a comma works as the decimal point too, as German keyboards suggest. */
    private static double coordinate(String typed) {
        return Double.parseDouble(typed.trim().replace(',', '.'));
    }

    /** A bounded value as a slider, starting at the player's current value (ADR 0023). */
    private void promptSlider(Player viewer, String promptKey, float min, float max, float step, float initial, DoubleConsumer onValue) {
        GuiForm.builder(text("players.gui.actions.title", targetName))
                .number("value", text(promptKey), min, max, step, initial)
                .open(viewer, text("gui.confirm"), text("gui.cancel"),
                        response -> onValue.accept(response.number("value")),
                        () -> this.open(viewer));
    }

    /** The player's current value, or {@code fallback} if they are not on this server. */
    private float current(Player viewer, java.util.function.Function<Player, Float> value, float fallback) {
        Player target = Whereabouts.here(viewer, asked()).orElse(null);
        return target == null ? fallback : value.apply(target);
    }

    /** The player's maximum health - attributes can raise it above 20. */
    private float maxHealth(Player viewer) {
        Player target = Whereabouts.here(viewer, asked()).orElse(null);
        if (target == null) {
            return 20;
        }
        AttributeInstance attribute = target.getAttribute(Attribute.MAX_HEALTH);
        return attribute == null ? 20 : (float) attribute.getValue();
    }

    private void promptWholeNumber(Player viewer, String promptKey, String current, IntConsumer onValue) {
        GuiTextInput.request(viewer, text("players.gui.actions.title", targetName), text(promptKey), current,
                text("gui.confirm"), text("gui.cancel"),
                submitted -> {
                    try {
                        onValue.accept(Integer.parseInt(submitted.trim()));
                    } catch (NumberFormatException | NullPointerException e) {
                        viewer.sendMessage(text("command.error.invalid-number", submitted == null ? "" : submitted));
                        this.open(viewer);
                    }
                },
                () -> this.open(viewer));
    }

    private <I> void runAction(Player viewer, ActionId id, I input) {
        Runnable next = GuiActions.ifStillThere(viewer, () -> afterwards(viewer));
        ctx.actionExecutor().<I, Object>execute(id, GuiActions.contextFor(viewer, asked()), input)
                .whenComplete((result, error) -> ctx.scheduler().runOnMainThread(() -> {
                    if (!viewer.isOnline()) {
                        return;
                    }
                    if (error != null) {
                        PlayerGuiActions.notifyError(viewer, messages);
                    } else {
                        PlayerGuiActions.notifyResult(viewer, messages, result);
                    }
                    next.run();
                }));
    }
}
