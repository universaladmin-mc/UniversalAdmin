package dev.universaladmin.modules.whitelist.gui;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.time.DurationParseException;
import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPage;
import dev.universaladmin.gui.SelectionDialog;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.whitelist.WhitelistPermissions;
import dev.universaladmin.modules.whitelist.WhitelistPlayers;
import dev.universaladmin.modules.whitelist.WhitelistScope;
import dev.universaladmin.modules.whitelist.WhitelistSettings;
import dev.universaladmin.modules.whitelist.action.AddWhitelistEntryInput;
import dev.universaladmin.modules.whitelist.action.WhitelistActionIds;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

/**
 * Adding somebody to a whitelist: one form with the name, for how long and
 * why - also for a friend who has never been here, which is what a whitelist
 * is mostly for. It counts at once: a form is a question already, and an entry
 * is removed again just as fast. A list to choose from only comes up if the
 * name is not anybody's whole name but a part of some.
 */
final class WhitelistAddForm {

    /** What was typed - the form comes back with it if something in it was wrong. */
    private record Typed(String name, String duration, String ownDuration, String reason) {

        private static final Typed NOTHING = new Typed("", PERMANENT, "", "");
    }

    private static final String PERMANENT = "permanent";
    private static final int NAME_LENGTH = 40;
    private static final int REASON_LENGTH = 255;

    private final WhitelistGuiContext ctx;
    private final WhitelistScope scope;
    private final GuiPage caller;

    WhitelistAddForm(WhitelistGuiContext ctx, WhitelistScope scope, GuiPage caller) {
        this.ctx = ctx;
        this.scope = scope;
        this.caller = caller;
    }

    void open(Player viewer) {
        open(viewer, Typed.NOTHING);
    }

    private void open(Player viewer, Typed typed) {
        LocaleScope.run(ctx.messages().localeOf(viewer), () -> {
            boolean temporary = viewer.hasPermission(WhitelistPermissions.TEMPORARY.value());
            GuiForm.Builder form = GuiForm.builder(text(scope == WhitelistScope.NETWORK ? "whitelist.gui.add.network-title" : "whitelist.gui.add.title"))
                    .text("name", text("whitelist.gui.add.name"), typed.name(), NAME_LENGTH);
            if (temporary) {
                form.choice("duration", text("whitelist.gui.add.duration"), List.of(
                                new GuiForm.Option(PERMANENT, text("whitelist.gui.add.permanent")),
                                new GuiForm.Option("1d", text("whitelist.gui.add.one-day")),
                                new GuiForm.Option("7d", text("whitelist.gui.add.seven-days")),
                                new GuiForm.Option("30d", text("whitelist.gui.add.thirty-days"))), typed.duration())
                        .text("own", text("whitelist.gui.add.own-duration"), typed.ownDuration(), 32);
            }
            form.text("reason", text("whitelist.gui.add.reason"), typed.reason(), REASON_LENGTH)
                    .open(viewer, text("whitelist.gui.add.submit"), text("gui.cancel"),
                            response -> submitted(viewer, new Typed(response.text("name").trim(),
                                    temporary ? response.choice("duration") : PERMANENT, response.text("own").trim(), response.text("reason").trim())),
                            () -> caller.open(viewer));
        });
    }

    private void submitted(Player viewer, Typed typed) {
        if (typed.name().isEmpty()) {
            say(viewer, "whitelist.gui.add.name-missing");
            open(viewer, typed);
            return;
        }
        String duration = typed.ownDuration().isEmpty() ? typed.duration() : typed.ownDuration();
        Instant expiresAt;
        try {
            expiresAt = expiry(duration, Instant.now());
        } catch (DurationParseException e) {
            say(viewer, "command.error.invalid-duration", duration);
            open(viewer, typed);
            return;
        }
        // Asking for the account takes a moment: who went elsewhere meanwhile gets no menu any more, but whom they typed is still added.
        Consumer<Runnable> menu = GuiActions.ifStillThere(viewer, (Runnable next) -> next.run());
        // Bukkit's own list of everybody who has been here must be read on the main thread, which this is.
        OfflinePlayer[] seen = Bukkit.getOfflinePlayers();
        int max = ctx.settings().get(WhitelistSettings.SEARCH_MAX_RESULTS);
        ctx.scheduler().supplyAsync(() -> WhitelistPlayers.matching(
                        Arrays.stream(seen).flatMap(WhitelistPlayers::namesOf).toList(), typed.name(), max))
                .thenAccept(matches -> onMainThread(viewer, () -> found(viewer, typed, expiresAt, matches, menu)));
    }

    /** When {@code duration} from now is over; {@code null} for never. */
    static Instant expiry(String duration, Instant now) throws DurationParseException {
        return PERMANENT.equals(duration) ? null : DurationParser.parse(duration).map(now::plus).orElse(null);
    }

    private void found(Player viewer, Typed typed, Instant expiresAt, List<PlayerRef> matches, Consumer<Runnable> menu) {
        if (matches.size() == 1 && matches.getFirst().name().equalsIgnoreCase(typed.name())) {
            add(viewer, typed, expiresAt, matches.getFirst(), () -> menu.accept(() -> caller.open(viewer)));
            return;
        }
        WhitelistPlayers.resolve(viewer, typed.name()).handle((account, error) -> error == null ? account : Optional.<PlayerRef>empty())
                .thenAccept(account -> onMainThread(viewer, () -> {
                    if (matches.isEmpty()) {
                        account.ifPresentOrElse(player -> add(viewer, typed, expiresAt, player, () -> menu.accept(() -> caller.open(viewer))),
                                () -> {
                                    WhitelistPlayers.behind(viewer, typed.name()).ifPresentOrElse(
                                            real -> say(viewer, "whitelist.action.nick-of", typed.name(), real),
                                            () -> say(viewer, "whitelist.gui.add.no-account", typed.name()));
                                    menu.accept(() -> open(viewer, typed));
                                });
                    } else {
                        menu.accept(() -> choose(viewer, typed, expiresAt, account, matches));
                    }
                }));
    }

    /** The typed name is part of some names here - and perhaps the whole name of somebody who was never here. */
    private void choose(Player viewer, Typed typed, Instant expiresAt, Optional<PlayerRef> account, List<PlayerRef> matches) {
        List<PlayerRef> players = new ArrayList<>();
        account.ifPresent(players::add);
        players.addAll(matches);
        SelectionDialog.open(viewer, ctx.framework(), ctx.messages(), ctx.scheduler(), text("whitelist.gui.add.select-player"), players,
                player -> GuiItem.playerHead(viewer, player, Component.text(player.name(), NamedTextColor.GOLD),
                        List.of(text(account.filter(player::equals).isPresent() ? "whitelist.gui.add.never-here" : "whitelist.gui.add.was-here"),
                                text("gui.hint.choose"))),
                (selectCtx, player) -> add(viewer, typed, expiresAt, player, () -> caller.open(viewer)));
    }

    private void add(Player viewer, Typed typed, Instant expiresAt, PlayerRef player, Runnable afterwards) {
        PlayerNames.remember(player.id(), player.name());
        // The account is on the list, also if it was found by a nick.
        WhitelistGuiActions.runAction(ctx, viewer, player, scope == WhitelistScope.NETWORK ? WhitelistActionIds.NETWORK_ADD : WhitelistActionIds.ADD,
                new AddWhitelistEntryInput(player.id(), PlayerNames.real(player.id(), player.name()),
                        typed.reason().isEmpty() ? null : typed.reason(), null, expiresAt), afterwards);
    }

    private void say(Player viewer, String problem, Object... args) {
        viewer.sendMessage(ComponentMessages.render(ctx.messages().get(viewer, MessageKey.of(problem), args)));
    }

    private void onMainThread(Player viewer, Runnable task) {
        ctx.scheduler().runOnMainThread(() -> {
            if (viewer.isOnline()) {
                LocaleScope.run(ctx.messages().localeOf(viewer), task);
            }
        });
    }

    private Component text(String key, Object... args) {
        return ComponentMessages.render(ctx.messages().get(MessageKey.of(Objects.requireNonNull(key)), args));
    }
}
