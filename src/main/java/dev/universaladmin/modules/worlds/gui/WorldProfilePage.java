package dev.universaladmin.modules.worlds.gui;

import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.Question;
import dev.universaladmin.gui.SelectionDialog;
import dev.universaladmin.gui.UndoableClick;
import dev.universaladmin.localization.GameNames;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.worlds.WeatherState;
import dev.universaladmin.modules.worlds.WorldFormat;
import dev.universaladmin.modules.worlds.WorldProfileSnapshot;
import dev.universaladmin.modules.worlds.WorldTime;
import dev.universaladmin.modules.worlds.WorldsPermissions;
import dev.universaladmin.modules.worlds.action.SetWorldDifficultyInput;
import dev.universaladmin.modules.worlds.action.SetWorldSpawnInput;
import dev.universaladmin.modules.worlds.action.SetWorldTimeInput;
import dev.universaladmin.modules.worlds.action.SetWorldWeatherInput;
import dev.universaladmin.modules.worlds.action.SpawnMove;
import dev.universaladmin.modules.worlds.action.WorldActionIds;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Ephemeral World Profile page - built fresh per click with the target
 * world's name baked in (like {@code PlayerProfilePage}/{@code
 * ModeratePlayerPage}), not registered in {@code GuiRegistry}. Re-resolves
 * the live {@link World} by name on every render rather than holding a
 * {@link World} reference, since a world can be unloaded/reloaded between
 * clicks.
 */
public final class WorldProfilePage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("worlds.profile");

    private final WorldsGuiContext ctx;
    private final String worldName;

    public WorldProfilePage(WorldsGuiContext ctx, String worldName) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
        this.worldName = worldName;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, WorldsPermissions.VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        return Component.text(worldName);
    }

    /** Players, chunks, entities and the time change while you look. */
    @Override
    public boolean live() {
        return true;
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            view.place(GuiLayout.CENTER_SLOT, GuiItem.of(framework.icons().empty(), text("worlds.gui.not-found")));
            return;
        }

        boolean includeSeed = viewer.hasPermission(WorldsPermissions.VIEW_SEED.value());
        WorldProfileSnapshot snapshot = ctx.infoService().profile(world, includeSeed, viewer);
        GuiRows.place(view, viewer, 0, 0, GuiGlass.LIGHT_BLUE, text("worlds.gui.row.world"), infoTiles(snapshot));
        GuiRows.place(view, viewer, 1, 0, GuiGlass.LIME, text("worlds.gui.row.settings"), settingButtons(viewer, snapshot));
        GuiRows.place(view, viewer, 2, 0, GuiGlass.BLUE, text("worlds.gui.row.go"), List.of(
                new GuiButton(GuiItem.of(Material.ENDER_PEARL, text("worlds.gui.buttons.teleport")),
                        WorldsPermissions.TELEPORT, clickCtx -> teleport(clickCtx.viewer()))));
    }

    private List<GuiButton> infoTiles(WorldProfileSnapshot snapshot) {
        List<Component> header = new ArrayList<>();
        header.add(value("worlds.gui.field.environment", text("worlds.gui.environment." + snapshot.environment().name().toLowerCase(Locale.ROOT))));
        if (snapshot.seed() != null) {
            header.add(value("worlds.gui.field.seed", Component.text(snapshot.seed())));
        }
        return List.of(
                GuiButton.display(GuiItem.of(WorldsGuiFormat.material(snapshot.environment()),
                        Component.text(snapshot.name(), NamedTextColor.GOLD), header)),
                GuiButton.display(GuiItem.of(Material.PLAYER_HEAD, value("worlds.gui.field.players", Component.text(snapshot.players())))),
                GuiButton.display(GuiItem.of(Material.FILLED_MAP, value("worlds.gui.field.chunks", Component.text(snapshot.loadedChunks())))),
                GuiButton.display(GuiItem.of(Material.ARMOR_STAND, value("worlds.gui.field.entities", Component.text(snapshot.entities())))),
                GuiButton.display(GuiItem.of(Material.COMPASS, value("worlds.gui.field.spawn", Component.text(WorldFormat.block(snapshot.spawn()))),
                        wrapped("worlds.gui.field.spawn-lore"))));
    }

    /** Each one shows what it is now and changes it on a click; only the overworld has a time and weather of its own. */
    private List<GuiButton> settingButtons(Player viewer, WorldProfileSnapshot snapshot) {
        Component change = text("worlds.gui.hint.change");
        boolean sky = snapshot.environment() != World.Environment.NETHER && snapshot.environment() != World.Environment.THE_END;
        GuiButton time = new GuiButton(GuiItem.of(Material.CLOCK, sky
                ? value("worlds.gui.field.time", Component.text(GameNames.clock(snapshot.time()))) : text("worlds.gui.field.time"),
                List.of(text("worlds.gui.field.ticks", Long.toString(snapshot.time())), change)),
                WorldsPermissions.TIME, clickCtx -> promptTime(clickCtx.viewer(), snapshot.time()));
        GuiButton weather = new GuiButton(GuiItem.of(WorldsGuiFormat.material(WeatherState.of(snapshot.storm(), snapshot.thundering())), sky
                ? value("worlds.gui.field.weather", Component.text(WorldsGuiFormat.weatherLabel(messages, snapshot.storm(), snapshot.thundering())))
                : text("worlds.gui.field.weather"), List.of(change)),
                WorldsPermissions.WEATHER, clickCtx -> promptWeather(clickCtx.viewer(), WeatherState.of(snapshot.storm(), snapshot.thundering())));
        GuiButton spawnHere = new GuiButton(GuiItem.of(Material.RED_BED, text("worlds.gui.buttons.set-spawn"),
                wrapped("worlds.gui.buttons.set-spawn-lore")),
                WorldsPermissions.SPAWN, clickCtx -> askSpawn(clickCtx.viewer()));
        return List.of(
                sky ? time : time.unavailable(text("worlds.gui.no-sky")),
                sky ? weather : weather.unavailable(text("worlds.gui.no-sky")),
                new GuiButton(GuiItem.of(WorldsGuiFormat.material(snapshot.difficulty()),
                        value("worlds.gui.field.difficulty", GameNames.difficulty(snapshot.difficulty())), List.of(change)),
                        WorldsPermissions.DIFFICULTY, clickCtx -> promptDifficulty(clickCtx.viewer(), snapshot.difficulty())),
                new GuiButton(GuiItem.of(Material.MAP, value("worlds.gui.field.border-size", Component.text(WorldFormat.number(snapshot.border().size()))),
                        List.of(change)),
                        WorldsPermissions.BORDER, clickCtx -> clickCtx.open(new WorldBorderPage(ctx, worldName))),
                new GuiButton(GuiItem.of(Material.COMMAND_BLOCK, text("worlds.gui.buttons.gamerules"),
                        List.of(text("worlds.gui.buttons.gamerules-lore"), text("gui.hint.open"))),
                        WorldsPermissions.GAMERULE, clickCtx -> clickCtx.open(new WorldGameRulesListPage(ctx, worldName))),
                viewer.getWorld().getName().equals(worldName) ? spawnHere
                        : spawnHere.unavailable(text("worlds.gui.buttons.set-spawn-elsewhere")));
    }

    /** {@code Label: value} as an item name - readable without hovering. */
    private Component value(String labelKey, Component value) {
        return WorldsGuiFormat.value(text(labelKey), value);
    }

    private void teleport(Player viewer) {
        WorldsGuiActions.runAction(ctx, viewer, WorldActionIds.TELEPORT_TO_SPAWN, worldName, () -> this.open(viewer));
    }

    /** The old spawn is nowhere to be seen afterwards - so it is asked for, named, and one click brings it back. */
    private void askSpawn(Player viewer) {
        World world = Bukkit.getWorld(worldName);
        if (world == null || !viewer.getWorld().equals(world)) {
            this.open(viewer);
            return;
        }
        // Where they stood when they clicked, not where they are pushed to while they read.
        Location here = viewer.getLocation();
        Question.ask(viewer, framework, messages, ctx.settings(), ConfirmationDialog.ask(text("worlds.gui.spawn.title", worldName))
                .icon(Material.RED_BED)
                .danger(ConfirmationDialog.DangerLevel.WARNING)
                .line(text("worlds.gui.spawn.now", WorldFormat.block(world.getSpawnLocation())))
                .line(text("worlds.gui.spawn.new", WorldFormat.block(here)))
                .line(text("worlds.gui.spawn.effect"))
                .confirmLabel(text("worlds.gui.spawn.confirm")), () -> setSpawn(viewer, here));
    }

    private void setSpawn(Player viewer, Location here) {
        ctx.undoable().<SetWorldSpawnInput, SpawnMove>run(viewer, WorldActionIds.SET_SPAWN, SetWorldSpawnInput.at(worldName, here),
                move -> SetWorldSpawnInput.at(worldName, move.before()), move -> movedSince(move.after()), () -> this.open(viewer));
    }

    private Optional<UndoableClick.Other> movedSince(Location expected) {
        World world = Bukkit.getWorld(worldName);
        if (world == null || WorldFormat.block(world.getSpawnLocation()).equals(WorldFormat.block(expected))) {
            return Optional.empty();
        }
        return Optional.of(new UndoableClick.Other(MessageKey.of("worlds.gui.field.spawn"), WorldFormat.block(world.getSpawnLocation())));
    }

    /** A time of day to choose, or an own one (ADR 0023) - nobody has to know what a tick is. */
    private void promptTime(Player viewer, long ticks) {
        List<GuiForm.Option> options = Arrays.stream(WorldTime.values())
                .map(time -> new GuiForm.Option(time.name(), text("worlds.gui.time." + time.name().toLowerCase(Locale.ROOT))))
                .toList();
        GuiForm.builder(text("worlds.gui.buttons.set-time"))
                .message(text("worlds.gui.prompt.time-now", GameNames.clock(ticks)))
                .choice("preset", text("worlds.gui.prompt.time-preset"), options, null)
                .text("own", text("worlds.gui.prompt.time"), "", 8)
                .open(viewer, text("worlds.gui.prompt.submit"), text("gui.cancel"), response -> {
                    String own = response.textOrNull("own");
                    OptionalLong chosen = own == null ? OptionalLong.of(WorldTime.valueOf(response.choice("preset")).ticks()) : WorldTime.parse(own);
                    if (chosen.isEmpty()) {
                        viewer.sendMessage(text("worlds.gui.prompt.time-invalid", own));
                        this.open(viewer);
                        return;
                    }
                    WorldsGuiActions.runAction(ctx, viewer, WorldActionIds.SET_TIME,
                            new SetWorldTimeInput(worldName, chosen.getAsLong()), () -> this.open(viewer));
                }, () -> this.open(viewer));
    }

    private void promptWeather(Player viewer, WeatherState current) {
        SelectionDialog.open(viewer, framework, messages, ctx.scheduler(), text("worlds.gui.buttons.set-weather"),
                List.of(WeatherState.values()),
                state -> choice(WorldsGuiFormat.material(state), text("worlds.gui.weather." + state.name().toLowerCase(Locale.ROOT)), state == current),
                (selectCtx, state) -> WorldsGuiActions.runAction(
                        ctx, viewer, WorldActionIds.SET_WEATHER, new SetWorldWeatherInput(worldName, state), () -> this.open(viewer)));
    }

    private void promptDifficulty(Player viewer, Difficulty current) {
        SelectionDialog.open(viewer, framework, messages, ctx.scheduler(), text("worlds.gui.buttons.set-difficulty"),
                List.of(Difficulty.values()),
                difficulty -> choice(WorldsGuiFormat.material(difficulty), GameNames.difficulty(difficulty), difficulty == current),
                (selectCtx, difficulty) -> WorldsGuiActions.runAction(ctx, viewer, WorldActionIds.SET_DIFFICULTY,
                        new SetWorldDifficultyInput(worldName, difficulty), () -> this.open(viewer)));
    }

    private GuiItem choice(Material material, Component name, boolean current) {
        return GuiItem.of(material, name, List.of(text(current ? "gui.hint.current" : "gui.hint.choose"))).glint(current);
    }
}
