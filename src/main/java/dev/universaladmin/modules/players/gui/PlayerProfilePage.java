package dev.universaladmin.modules.players.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.PlayerMenuButtons;
import dev.universaladmin.gui.PlayerMenuEntry;
import dev.universaladmin.gui.PlayerRecord;
import dev.universaladmin.localization.Dates;
import dev.universaladmin.localization.Durations;
import dev.universaladmin.localization.GameNames;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.modules.players.PlayerPermissions;
import dev.universaladmin.modules.players.PlayerSnapshot;
import dev.universaladmin.modules.players.action.GetPlayerIpAddressAction;
import dev.universaladmin.modules.players.action.PlayerTargetInput;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkVisibility;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;

/**
 * A player's profile, the hub for everything about them. On the left what
 * is known: who and whether something is in force against them, where, for
 * how long, how they are. Beside it four rows - what is on record, going
 * there and looking, punishing, helping - in which every button has its own
 * place ({@link ProfilePlaces}): what cannot work right now is grey and says
 * why, what the viewer may not do is not there. Below the previous and next
 * online player.
 *
 * <p>Ephemeral like {@code AuditLogDetailPage} - built fresh per click with
 * the target baked in via the constructor, never registered in
 * {@code GuiRegistry}. What has to be looked up in the database (numbers,
 * punishments in force) comes in after the page is drawn.
 */
public final class PlayerProfilePage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("players.profile");

    private final PlayerGuiContext ctx;
    private final UUID targetId;
    private final String targetName;
    private final PlayerRef target;
    private final PlayerMenuButtons buttons;

    public PlayerProfilePage(PlayerGuiContext ctx, UUID targetId, String targetName) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
        this.targetId = targetId;
        this.targetName = targetName;
        this.target = new PlayerRef(targetId, targetName);
        this.buttons = new PlayerMenuButtons(ctx.messages(), ctx.scheduler());
    }

    @Override
    protected Component title(Player viewer) {
        return Component.text(targetName);
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        renderPlaceholder(context.view(), framework.icons().loading(), text("gui.loading"));
        Player viewer = context.viewer();

        ctx.playerService().snapshot(targetId, viewer)
                .whenComplete((snapshot, error) -> ctx.scheduler().runOnMainThread(() -> {
                    if (!stillOpen(context)) {
                        return;
                    }
                    if (error != null) {
                        renderPlaceholder(context.view(), framework.icons().error(), text("gui.error"));
                        return;
                    }
                    if (snapshot.isEmpty()) {
                        renderPlaceholder(context.view(), framework.icons().empty(), text("players.gui.not-found"));
                        return;
                    }
                    renderProfile(context.view(), viewer, snapshot.get());
                }));
    }

    private void renderProfile(GuiView view, Player viewer, PlayerSnapshot snapshot) {
        view.clearContentArea();
        Optional<NetworkPlayer> elsewhere = snapshot.online() ? Optional.empty() : elsewhere(viewer);
        placeHead(view, viewer, snapshot, elsewhere);
        view.place(ProfilePlaces.WHERE, location(snapshot, elsewhere));
        view.place(ProfilePlaces.TIMES, times(snapshot));
        view.place(ProfilePlaces.BODY, condition(snapshot));

        placeOwnButtons(view, viewer, snapshot, elsewhere);
        placeEntries(view, viewer, snapshot);
        placeLabels(view);
        placeToolbar(view, viewer, snapshot);
    }

    /** Name and state of the player; what is in force against them is known a moment later. */
    private void placeHead(GuiView view, Player viewer, PlayerSnapshot snapshot, Optional<NetworkPlayer> elsewhere) {
        Component presence = elsewhere.map(player -> text("players.gui.field.status-elsewhere", player.server()))
                .orElseGet(() -> text(snapshot.online() ? "players.gui.field.status-online" : "players.gui.field.status-offline"));
        boolean anywhere = snapshot.online() || elsewhere.isPresent();
        view.place(ProfilePlaces.STATE, head(anywhere, Component.text(targetName, NamedTextColor.GOLD), List.of(presence)));
        ctx.services().get(PlayerRecord.class).filter(record -> record.visibleTo(viewer)).ifPresent(record -> {
            String locale = LocaleScope.current();
            record.of(targetId).thenAccept(found -> ctx.scheduler().runOnMainThread(() -> LocaleScope.run(locale, () -> {
                if (!view.isOpenFor(viewer)) {
                    return;
                }
                PlayerRecord.Standing standing = found.get();
                List<Component> lore = new ArrayList<>();
                lore.add(presence);
                lore.addAll(standing.lines());
                view.place(ProfilePlaces.STATE, head(anywhere, Component.join(JoinConfiguration.noSeparators(),
                        Component.text(targetName, NamedTextColor.GOLD), Component.text(" - ", NamedTextColor.GRAY), standing.text()), lore)
                        .glint(standing.inForce()));
            })));
        });
    }

    private GuiItem head(boolean online, Component name, List<Component> lore) {
        return online ? GuiItem.playerHead(Bukkit.getOfflinePlayer(targetId), name, lore) : GuiItem.of(Material.SKELETON_SKULL, name, lore);
    }

    /** What this module does itself. Everything here needs the player on this server. */
    private void placeOwnButtons(GuiView view, Player viewer, PlayerSnapshot snapshot, Optional<NetworkPlayer> elsewhere) {
        PlayerActionsPage actions = new PlayerActionsPage(ctx, targetId, targetName, this);
        Component missing = elsewhere.map(player -> text("players.gui.unavailable.elsewhere", player.server()))
                .orElseGet(() -> text("players.gui.unavailable.offline"));
        Map<Integer, GuiButton> own = new LinkedHashMap<>();
        own.put(ProfilePlaces.TELEPORT, actions.goThere(viewer));
        own.put(ProfilePlaces.INVENTORY, new GuiButton(GuiItem.of(Material.CHEST, text("players.gui.profile.inventory")),
                PlayerPermissions.INVENTORY_VIEW, click -> click.open(new PlayerInventoryPage(ctx, targetId, targetName))));
        own.put(ProfilePlaces.ENDER_CHEST, new GuiButton(GuiItem.of(Material.ENDER_CHEST, text("players.gui.profile.enderchest")),
                PlayerPermissions.ENDERCHEST_VIEW, click -> click.open(new PlayerEnderChestPage(ctx, targetId, targetName))));
        own.put(ProfilePlaces.EFFECTS, GuiButton.of(GuiItem.of(Material.BREWING_STAND, text("players.gui.profile.effects")),
                click -> click.open(new PlayerEffectsPage(ctx, targetId, targetName))));
        own.put(ProfilePlaces.BRING, actions.bring());
        own.put(ProfilePlaces.HEAL, actions.heal());
        own.put(ProfilePlaces.FEED, actions.feed());
        own.put(ProfilePlaces.FLY, actions.fly(Bukkit.getPlayer(targetId)));
        own.put(ProfilePlaces.ACTIONS, GuiButton.of(GuiItem.of(Material.COMMAND_BLOCK, text("players.gui.profile.actions")),
                click -> click.open(new PlayerActionsPage(ctx, targetId, targetName))));
        own.forEach((slot, button) -> view.place(slot, snapshot.online() ? button : button.unavailable(missing), viewer));
    }

    /**
     * The buttons other modules and extensions contribute
     * ({@link PlayerMenuEntry}). One of an extension that needs the player
     * online is left out while they are not - it was never asked to draw
     * itself without them.
     */
    private void placeEntries(GuiView view, Player viewer, PlayerSnapshot snapshot) {
        List<PlayerMenuEntry> others = new ArrayList<>();
        for (PlayerMenuEntry entry : ctx.playerMenu().entries()) {
            if (entry.requiresOnline() && !snapshot.online() || !entry.visible(viewer, target)) {
                continue;
            }
            OptionalInt place = ProfilePlaces.of(entry);
            if (place.isPresent()) {
                buttons.place(view, place.getAsInt(), entry, viewer, target);
            } else if (entry.permission() == null || viewer.hasPermission(entry.permission().value())) {
                others.add(entry);
            }
        }
        int shown = ProfilePlaces.shown(others);
        for (int i = 0; i < shown; i++) {
            buttons.place(view, ProfilePlaces.FIRST_OTHER + i, others.get(i), viewer, target);
        }
        if (shown < others.size()) {
            List<PlayerMenuEntry> rest = others.subList(shown, others.size());
            view.place(ProfilePlaces.LAST_OTHER, GuiButton.of(GuiItem.of(Material.BUNDLE, text("players.gui.profile.more", rest.size())),
                    click -> click.open(new MoreButtonsPage(ctx, target, rest))), viewer);
        }
    }

    /** A label in front of each row that has something in it. */
    private void placeLabels(GuiView view) {
        label(view, ProfilePlaces.RECORD_LABEL, GuiGlass.BLUE, "players.gui.profile.group.record");
        label(view, ProfilePlaces.GO_LABEL, GuiGlass.CYAN, "players.gui.profile.group.go");
        label(view, ProfilePlaces.PUNISH_LABEL, GuiGlass.RED, "players.gui.profile.group.punish");
        label(view, ProfilePlaces.HELP_LABEL, GuiGlass.LIME, "players.gui.profile.group.help");
    }

    private void label(GuiView view, int slot, GuiGlass glass, String key) {
        for (int column = 1; column < GuiLayout.COLUMNS - 1; column++) {
            if (view.isTaken(slot + column)) {
                view.place(slot, GuiItem.glass(glass, text(key), List.of()));
                return;
            }
        }
    }

    /** The previous and next online player (by name) either side, UUID and address in the middle. */
    private void placeToolbar(GuiView view, Player viewer, PlayerSnapshot snapshot) {
        view.place(ProfilePlaces.UUID, GuiButton.of(
                GuiItem.of(Material.NAME_TAG, text("players.gui.profile.uuid"),
                        List.of(Component.text(targetId.toString(), NamedTextColor.GRAY), text("players.gui.profile.copy-hint"))),
                click -> toCopy(click.viewer(), "players.gui.profile.uuid-chat", targetId.toString())), viewer);
        placeAddress(view, viewer, snapshot.online());

        List<Player> online = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.equals(viewer) || viewer.canSee(player)) {
                online.add(player);
            }
        }
        online.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
        int index = -1;
        for (int i = 0; i < online.size(); i++) {
            if (online.get(i).getUniqueId().equals(targetId)) {
                index = i;
            }
        }
        if (index < 0 || online.size() < 2) {
            return;
        }
        Player previous = online.get((index - 1 + online.size()) % online.size());
        Player next = online.get((index + 1) % online.size());
        view.place(ProfilePlaces.PREVIOUS, neighbour(previous, "players.gui.profile.previous"), viewer);
        view.place(ProfilePlaces.NEXT, neighbour(next, "players.gui.profile.next"), viewer);
    }

    /** Looking the address up is logged, so it takes a click - opening a profile does not mean wanting to know it. */
    private void placeAddress(GuiView view, Player viewer, boolean online) {
        GuiButton button = new GuiButton(GuiItem.of(Material.TRIPWIRE_HOOK, text("players.gui.profile.ip"), List.of(text("players.gui.profile.ip-hint"))),
                PlayerPermissions.IP, click -> GuiActions.<PlayerTargetInput, String>run(ctx.actionExecutor(), ctx.scheduler(), messages,
                        click.viewer(), GetPlayerIpAddressAction.ID, new PlayerTargetInput(targetId), address -> showAddress(view, click.viewer(), address)));
        view.place(ProfilePlaces.IP_ADDRESS, online ? button : button.unavailable(text("players.gui.unavailable.not-here")), viewer);
    }

    private void showAddress(GuiView view, Player viewer, String address) {
        LocaleScope.run(messages.localeOf(viewer), () -> {
            if (view.isOpenFor(viewer)) {
                view.place(ProfilePlaces.IP_ADDRESS, new GuiButton(GuiItem.of(Material.TRIPWIRE_HOOK, text("players.gui.profile.ip-shown", address),
                        List.of(text("players.gui.profile.copy-hint"))), PlayerPermissions.IP,
                        click -> toCopy(click.viewer(), "players.gui.profile.ip-chat", address)), viewer);
            }
        });
    }

    /** Into the chat, where a click copies it - a menu cannot. */
    private void toCopy(Player viewer, String labelKey, String value) {
        viewer.sendMessage(text(labelKey, targetName).append(Component.text(value, NamedTextColor.WHITE)
                .clickEvent(ClickEvent.copyToClipboard(value))
                .hoverEvent(HoverEvent.showText(text("players.gui.profile.copy-hint")))));
    }

    /** In place of this profile - "back" still leads to where the first one was opened from. */
    private GuiButton neighbour(Player player, String labelKey) {
        return GuiButton.of(GuiItem.playerHead(player, text(labelKey, player.getName()), List.of()),
                click -> new PlayerProfilePage(ctx, player.getUniqueId(), player.getName()).open(click.viewer()));
    }

    /** Where the player is, if they are online on another server of the network - and the viewer may see them there. */
    private Optional<NetworkPlayer> elsewhere(Player viewer) {
        if (!ctx.network().enabled()) {
            return Optional.empty();
        }
        return ctx.network().player(targetId)
                .filter(player -> !player.server().equalsIgnoreCase(ctx.network().serverName()))
                .filter(player -> NetworkVisibility.canSee(viewer, ctx.network(), player));
    }

    private GuiItem location(PlayerSnapshot snapshot, Optional<NetworkPlayer> elsewhere) {
        List<Component> lines = new ArrayList<>();
        if (ctx.network().enabled() && (snapshot.online() || elsewhere.isPresent())) {
            lines.add(line("players.gui.field.server", elsewhere.map(NetworkPlayer::server).orElse(ctx.network().serverName())));
        }
        if (snapshot.world() != null) {
            lines.add(line("players.gui.field.world", snapshot.world()));
            lines.add(line("players.gui.field.coordinates", PlayerGuiFormat.coordinates(snapshot.x(), snapshot.y(), snapshot.z())));
        }
        if (snapshot.respawnLocation() != null) {
            lines.add(line("players.gui.field.respawn-location", snapshot.respawnLocation()));
        }
        String where = elsewhere.map(NetworkPlayer::server).orElse(snapshot.online() ? snapshot.world() : null);
        return GuiItem.of(Material.COMPASS, where == null ? text("players.gui.profile.info.nowhere") : text("players.gui.profile.info.where", where), lines);
    }

    /** The first join counts for the whole network, the playtime only for this server - so it says so. */
    private GuiItem times(PlayerSnapshot snapshot) {
        List<Component> lines = new ArrayList<>();
        lines.add(line("players.gui.field.first-join", date(snapshot.firstJoin())));
        lines.add(line("players.gui.field.last-join", date(snapshot.lastSeen())));
        if (snapshot.sessionDuration() != null) {
            lines.add(line("players.gui.field.session-duration", Durations.left(messages, snapshot.sessionDuration())));
        }
        String played = snapshot.totalPlaytime() == null ? "-" : Durations.left(messages, snapshot.totalPlaytime());
        return GuiItem.of(Material.CLOCK, text(ctx.network().enabled() ? "players.gui.profile.info.played-here" : "players.gui.profile.info.played", played), lines);
    }

    private String date(Instant instant) {
        return instant == null ? "-" : Dates.dateTime(messages, instant);
    }

    private GuiItem condition(PlayerSnapshot snapshot) {
        List<Component> lines = new ArrayList<>();
        if (snapshot.gamemode() != null) {
            lines.add(line("players.gui.field.gamemode", GameNames.gameMode(snapshot.gamemode())));
        }
        if (snapshot.food() != null) {
            String saturation = snapshot.saturation() == null ? "" : String.format(Locale.ROOT, " (%.1f)", snapshot.saturation());
            lines.add(line("players.gui.field.food", snapshot.food() + saturation));
        }
        if (snapshot.level() != null) {
            String progress = snapshot.experienceProgress() == null ? "" : " (%.0f%%)".formatted(snapshot.experienceProgress() * 100);
            lines.add(line("players.gui.field.level", snapshot.level() + progress));
        }
        if (snapshot.ping() != null) {
            lines.add(line("players.gui.field.ping", snapshot.ping() + " ms"));
        }
        if (snapshot.locale() != null) {
            lines.add(line("players.gui.field.locale", snapshot.locale()));
        }
        if (!snapshot.activeEffects().isEmpty()) {
            lines.add(line("players.gui.field.effects", Component.join(JoinConfiguration.commas(true),
                    snapshot.activeEffects().stream().map(PlayerProfilePage::effect).toList())));
        }
        Component name = snapshot.health() == null ? text("players.gui.profile.info.condition-unknown")
                : text("players.gui.profile.info.condition", "%.0f / %.0f".formatted(Math.ceil(snapshot.health()),
                        snapshot.maxHealth() == null ? 20.0 : snapshot.maxHealth()));
        return GuiItem.of(Material.GOLDEN_APPLE, name, lines);
    }

    /** "Speed 2 (1:30)" with the effect's name in the reader's language. */
    private static Component effect(PotionEffect effect) {
        long seconds = effect.getDuration() / 20L;
        String rest = effect.isInfinite() ? " " + (effect.getAmplifier() + 1)
                : " %d (%d:%02d)".formatted(effect.getAmplifier() + 1, seconds / 60, seconds % 60);
        return Component.join(JoinConfiguration.noSeparators(), GameNames.effect(effect.getType()), Component.text(rest));
    }

    private Component line(String labelKey, String value) {
        return line(labelKey, Component.text(value));
    }

    /** {@code Label: value} - the label from the language file, the value as it is. */
    private Component line(String labelKey, Component value) {
        return Component.join(JoinConfiguration.noSeparators(), text(labelKey).colorIfAbsent(NamedTextColor.GRAY),
                Component.text(": ", NamedTextColor.DARK_GRAY), value.colorIfAbsent(NamedTextColor.WHITE));
    }

    private void renderPlaceholder(GuiView view, Material material, Component label) {
        view.clearContentArea();
        view.place(GuiLayout.contentSlot(GuiLayout.contentSize() / 2), GuiItem.of(material, label));
    }

    private boolean stillOpen(GuiRenderContext context) {
        Player viewer = context.viewer();
        return context.view().isOpenFor(viewer);
    }
}
