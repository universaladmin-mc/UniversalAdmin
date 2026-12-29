package dev.universaladmin.gui;

import dev.universaladmin.core.PlayerDirectory;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.core.UniversalAdminProvider;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.player.Whereabouts;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.status.Nicks;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

/**
 * "Find a player" - how nearly every job in the menu starts: type a name or a
 * part of it, one hit opens the profile, several are a list. Finds everybody
 * who was ever here, in a network on any of its servers. Who is online but
 * hidden from the viewer is in the list like somebody who is not there, and so
 * is somebody nicked under their real name: whoever may not look behind nicks
 * finds them online by the nick, and by the nick only.
 */
public final class FindPlayer {

    private static final Logger LOGGER = Logger.getLogger(FindPlayer.class.getName());
    private static final int NAME_LENGTH = 40;
    /** Three pages of heads; whoever gets more types another letter. */
    private static final int LIMIT = 108;

    private final GuiFramework framework;
    private final MessageService messages;
    private final TaskScheduler scheduler;
    private final ServiceRegistry services;

    public FindPlayer(GuiFramework framework, MessageService messages, TaskScheduler scheduler, ServiceRegistry services) {
        this.framework = framework;
        this.messages = messages;
        this.scheduler = scheduler;
        this.services = services;
    }

    /** Whether there is anything to search and to open: both come from the Players module. */
    public boolean available() {
        return services.get(PlayerDirectory.class).isPresent() && services.get(PlayerTools.class).isPresent();
    }

    /** Asks {@code viewer} for a name; {@code onCancel} is where they came from. */
    public void ask(Player viewer, Runnable onCancel) {
        ask(viewer, "", onCancel);
    }

    private void ask(Player viewer, String typed, Runnable onCancel) {
        LocaleScope.run(messages.localeOf(viewer), () -> GuiForm.builder(text("gui.find-player.title"))
                .text("name", text("gui.find-player.label"), typed, NAME_LENGTH)
                .open(viewer, text("gui.search.submit"), text("gui.cancel"),
                        response -> search(viewer, response.text("name").trim(), onCancel), onCancel));
    }

    private void search(Player viewer, String typed, Runnable onCancel) {
        PlayerDirectory directory = services.get(PlayerDirectory.class).orElse(null);
        if (typed.isEmpty() || directory == null) {
            onCancel.run();
            return;
        }
        Consumer<Runnable> menu = GuiActions.ifStillThere(viewer, (Runnable next) -> next.run());
        // The exact name on its own: with a short one it may be beyond the limit of the search.
        directory.findByName(typed).thenCombine(directory.search(typed, LIMIT), (exact, found) -> {
            Set<PlayerRef> all = new LinkedHashSet<>();
            exact.ifPresent(all::add);
            all.addAll(found);
            return all;
        }).whenComplete((found, error) -> scheduler.runOnMainThread(
                () -> menu.accept(() -> LocaleScope.run(messages.localeOf(viewer), () -> {
                    if (error != null) {
                        LOGGER.log(Level.WARNING, "Could not search for a player", error);
                        viewer.sendMessage(text("gui.error"));
                        onCancel.run();
                    } else {
                        found.addAll(nicked(viewer, typed, found, services.get(Nicks.class).map(Nicks::allKept).orElse(List.of()),
                                UniversalAdminProvider.find().map(UniversalAdmin::network).orElse(null)));
                        show(viewer, typed, found, onCancel);
                    }
                }))));
    }

    /**
     * Who is shown under a nick with {@code typed} in it - the directory knows real names only. Whoever is not here is
     * found by the whole nick only, as in the commands: after a ban it is all that some staff know.
     */
    static List<PlayerRef> nicked(Player viewer, String typed, Collection<PlayerRef> found, Collection<Nicks.Nick> nicks, NetworkService network) {
        String part = typed.toLowerCase(Locale.ROOT);
        return nicks.stream()
                .filter(nick -> nick.name().toLowerCase(Locale.ROOT).contains(part))
                .map(nick -> new PlayerRef(nick.playerId(), nick.name()))
                .filter(player -> player.name().equalsIgnoreCase(typed) || Whereabouts.here(viewer, player).isPresent()
                        || network != null && Whereabouts.inNetwork(viewer, network, player).isPresent())
                // Whoever may look behind the nick has them in the list already, if the real name fits as well.
                .filter(player -> found.stream().noneMatch(known -> known.id().equals(player.id()) && !PlayerNames.isBehindNick(viewer, known)))
                .toList();
    }

    private void show(Player viewer, String typed, Collection<PlayerRef> found, Runnable onCancel) {
        if (found.isEmpty()) {
            viewer.sendMessage(text("gui.find-player.nobody", typed));
            ask(viewer, typed, onCancel);
            return;
        }
        // The form closed the menu it was opened from; "back" still leads there.
        framework.sessions().sessionFor(viewer.getUniqueId()).pushHistory(onCancel);
        if (found.size() == 1) {
            open(viewer, found.iterator().next());
            return;
        }
        if (found.size() >= LIMIT) {
            viewer.sendMessage(text("gui.find-player.more"));
        }
        Set<PlayerRef> online = found.stream().filter(player -> Whereabouts.here(viewer, player).isPresent()).collect(Collectors.toSet());
        SelectionDialog.open(viewer, framework, messages, scheduler, text("gui.find-player.results", typed), ranked(found, typed, online),
                player -> GuiItem.playerHead(viewer, player,
                        Component.text(player.name(), online.contains(player) ? NamedTextColor.GREEN : NamedTextColor.WHITE), lore(viewer, player, online)),
                (context, player) -> open(viewer, player));
    }

    private List<Component> lore(Player viewer, PlayerRef player, Set<PlayerRef> online) {
        List<Component> lore = new ArrayList<>();
        lore.add(text(online.contains(player) ? "gui.find-player.online" : "gui.find-player.offline"));
        PlayerNames.revealedTo(viewer, player.id()).filter(real -> !real.equalsIgnoreCase(player.name()))
                .ifPresent(real -> lore.add(text("players.gui.row.nick", real)));
        lore.add(text("gui.find-player.open"));
        return lore;
    }

    private void open(Player viewer, PlayerRef player) {
        services.get(PlayerTools.class).ifPresent(tools -> tools.openProfile(viewer, player));
    }

    /** Whoever is called exactly that, then who is online, then whose name starts with it, each by name. */
    static List<PlayerRef> ranked(Collection<PlayerRef> found, String typed, Set<PlayerRef> online) {
        String needle = typed.toLowerCase(Locale.ROOT);
        return found.stream()
                .sorted(Comparator.comparing((PlayerRef player) -> !player.name().equalsIgnoreCase(typed))
                        .thenComparing(player -> !online.contains(player))
                        .thenComparing(player -> !player.name().toLowerCase(Locale.ROOT).startsWith(needle))
                        .thenComparing(PlayerRef::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private Component text(String key, Object... args) {
        return ComponentMessages.render(messages.get(MessageKey.of(key), args));
    }
}
