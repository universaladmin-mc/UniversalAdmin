package dev.universaladmin.gui;

import dev.universaladmin.command.Arguments;
import dev.universaladmin.core.PlayerDirectory;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.status.Nicks;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** The buttons of a filter that is about a player: type a name, pick from who is online, or everybody again. */
public final class PlayerChoice {

    private final GuiFramework framework;
    private final MessageService messages;
    private final TaskScheduler scheduler;
    private final ServiceRegistry services;

    public PlayerChoice(GuiFramework framework, MessageService messages, TaskScheduler scheduler, ServiceRegistry services) {
        this.framework = framework;
        this.messages = messages;
        this.scheduler = scheduler;
        this.services = services;
    }

    /**
     * @param viewer  who gets the buttons
     * @param current who is chosen, {@code null} for everybody
     * @param key     the texts: {@code key} with the name of the chosen one, {@code key-all}, and {@code key-title} as the question
     * @param reopen  shows these buttons again after a name nobody has
     * @param chosen  gets {@code null} for everybody
     */
    public List<GuiButton> buttons(
            Player viewer, PlayerRef current, String key, Consumer<Player> reopen, BiConsumer<GuiClickContext, PlayerRef> chosen) {
        List<GuiButton> buttons = new ArrayList<>();
        Component name = current == null ? text(key + "-all") : text(key, current.name());
        List<Component> lore = List.of(text("gui.filter.type-hint"));
        buttons.add(GuiButton.of(current == null ? GuiItem.of(Material.NAME_TAG, name, lore)
                : GuiItem.playerHead(viewer, current, name, lore).glint(true), click -> askForName(click, key, reopen, chosen)));
        buttons.add(GuiButton.of(GuiItem.of(Material.PLAYER_HEAD, text("gui.filter.online"), List.of(text("gui.hint.choose"))),
                click -> pickOnline(click, key, chosen)));
        GuiButton everybody = GuiButton.of(GuiItem.of(Material.BARRIER, text("gui.filter.everything")), click -> chosen.accept(click, null));
        buttons.add(current != null ? everybody : everybody.unavailable(text("gui.filter.not-set")));
        return buttons;
    }

    private void pickOnline(GuiClickContext click, String key, BiConsumer<GuiClickContext, PlayerRef> chosen) {
        SelectionDialog.open(click.viewer(), framework, messages, scheduler, text(key + "-title"), onlinePlayers(click.viewer()),
                player -> GuiItem.playerHead(player, Component.text(PlayerNames.shownTo(click.viewer(), player), NamedTextColor.WHITE), List.of()),
                (choice, player) -> chosen.accept(choice, new PlayerRef(player.getUniqueId(), PlayerNames.shownTo(choice.viewer(), player))));
    }

    /** Vanished staff stay hidden from a viewer who may not see them - as everywhere else. */
    static List<Player> onlinePlayers(Player viewer) {
        return Bukkit.getOnlinePlayers().stream().<Player>map(player -> player).filter(viewer::canSee).toList();
    }

    private void askForName(GuiClickContext click, String key, Consumer<Player> reopen, BiConsumer<GuiClickContext, PlayerRef> chosen) {
        Player viewer = click.viewer();
        GuiTextInput.request(viewer, text(key + "-title"), text("gui.filter.name"), "",
                text("gui.search.submit"), text("gui.cancel"),
                typed -> {
                    String name = typed.trim();
                    Consumer<Optional<PlayerRef>> next = GuiActions.ifStillThere(viewer, found -> LocaleScope.run(messages.localeOf(viewer), () -> {
                        if (found.isEmpty()) {
                            viewer.sendMessage(text("gui.filter.nobody", name));
                            reopen.accept(viewer);
                        } else {
                            PlayerNames.remember(found.get().id(), found.get().name());
                            chosen.accept(click, called(viewer, name, found.get()));
                        }
                    }));
                    find(services, name).whenComplete((found, error) -> scheduler.runOnMainThread(
                            () -> next.accept(error == null ? found : Optional.empty())));
                },
                () -> reopen.accept(viewer));
    }

    /** By the real name for whoever may see it, by what they typed for everybody else. */
    static PlayerRef called(Player viewer, String typed, PlayerRef found) {
        return PlayerNames.mayKnow(viewer, found.id()) ? new PlayerRef(found.id(), PlayerNames.real(found.id(), found.name()))
                : PlayerNames.asTyped(viewer, typed, found);
    }

    /** By the whole name, the way the commands do: online, in the server's cache, in the player directory, or by the nick they left under. */
    static CompletableFuture<Optional<PlayerRef>> find(ServiceRegistry services, String name) {
        Optional<PlayerRef> known = name.isEmpty() ? Optional.empty() : Arguments.knownPlayer(name);
        if (name.isEmpty() || known.isPresent()) {
            return CompletableFuture.completedFuture(known);
        }
        return services.get(PlayerDirectory.class).map(directory -> directory.findByName(name))
                .orElseGet(() -> CompletableFuture.completedFuture(Optional.empty()))
                .thenApply(found -> found.or(() -> services.get(Nicks.class).flatMap(nicks -> nicks.keptByName(name))
                        .map(nick -> new PlayerRef(nick.playerId(), nick.name()))));
    }

    private Component text(String key, Object... args) {
        return ComponentMessages.render(messages.get(MessageKey.of(key), args));
    }
}
