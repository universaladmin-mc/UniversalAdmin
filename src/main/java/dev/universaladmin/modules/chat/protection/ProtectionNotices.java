package dev.universaladmin.modules.chat.protection;

import dev.universaladmin.command.AdminCommand;
import dev.universaladmin.command.CommandRegistry;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.network.NetworkListener;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.status.Nicks;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Tells staff ({@link ProtectionPermissions#NOTIFY}) what somebody wrote, with
 * buttons for what they may do about it - here and on the other servers of
 * the network, each in their own language. Who may see the name behind a
 * nick is shown it; everybody else gets the name other players see.
 */
public final class ProtectionNotices implements NetworkListener {

    static final String NETWORK_TOPIC = "chat.protection";

    /** Books are long; the list of violations has the whole text. */
    private static final int MAX_TEXT = 200;

    private final MessageService messages;
    private final CommandRegistry commands;
    private final TaskScheduler scheduler;
    private final NetworkService network;
    private final SettingsService settings;
    private final Logger logger;

    public ProtectionNotices(MessageService messages, CommandRegistry commands, TaskScheduler scheduler, NetworkService network,
            SettingsService settings, Logger logger) {
        this.messages = messages;
        this.commands = commands;
        this.scheduler = scheduler;
        this.network = network;
        this.settings = settings;
        this.logger = logger;
    }

    /** An expression of the word list that takes too long to check. The log has it from {@link BlockedWordsFile}. */
    void switchedOff(String expression) {
        toStaff(viewer -> ComponentMessages.render(text("chat.protection.notice.switched-off", expression)));
    }

    /** Something found on this server. */
    public void announce(ViolationService.Notice notice) {
        String text = notice.text().length() <= MAX_TEXT ? notice.text() : notice.text().substring(0, MAX_TEXT) + "...";
        ViolationService.Notice shown = new ViolationService.Notice(notice.offender(), notice.rule(), notice.surface(), notice.reaction(),
                text.replace('\n', ' '));
        // Who keeps no violations does not want to find the messages in the log either.
        boolean keep = !settings.get(ProtectionSettings.KEEP_VIOLATIONS).isZero();
        logger.info("[Chat protection] " + shown.offender().realName() + ", " + shown.rule().id() + " (" + shown.reaction().id() + ", "
                + shown.surface().id() + ")" + (keep ? ": " + shown.text() : ""));
        deliver(shown, null);
        network.publish(NETWORK_TOPIC, Map.of(
                "player", shown.offender().id().toString(),
                "name", shown.offender().realName(),
                "shown", shown.offender().shownName(),
                "rule", shown.rule().id(),
                "surface", shown.surface().id(),
                "reaction", shown.reaction().id(),
                "text", shown.text()));
    }

    /** Something found on another server of the network. */
    @Override
    public void onMessage(NetworkMessage message) {
        // A newer version on the other server may have rules this one does not know.
        Optional<ProtectionRule> rule = ProtectionRule.byId(message.get("rule", ""));
        UUID playerId;
        try {
            playerId = UUID.fromString(message.get("player", ""));
        } catch (IllegalArgumentException e) {
            return;
        }
        String name = message.get("name", "?");
        rule.ifPresent(known -> deliver(new ViolationService.Notice(
                new ViolationService.Offender(playerId, name, message.get("shown", name)), known,
                Surface.byId(message.get("surface", "")), Reaction.byId(message.get("reaction", "")), message.get("text", "")), message.source()));
    }

    private void deliver(ViolationService.Notice notice, String server) {
        toStaff(viewer -> viewer.getUniqueId().equals(notice.offender().id()) ? null : render(viewer, notice, server));
    }

    /** @param notice what to tell a player, in their language, or {@code null} */
    private void toStaff(Function<Player, Component> notice) {
        scheduler.runOnMainThread(() -> {
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                if (!viewer.hasPermission(ProtectionPermissions.NOTIFY.value())) {
                    continue;
                }
                Component text = LocaleScope.call(messages.localeOf(viewer), () -> notice.apply(viewer));
                if (text != null) {
                    viewer.sendMessage(text);
                }
            }
        });
    }

    private Component render(Player viewer, ViolationService.Notice notice, String server) {
        ViolationService.Offender offender = notice.offender();
        boolean nicked = !offender.realName().equalsIgnoreCase(offender.shownName());
        boolean mayKnow = viewer.hasPermission(Nicks.SEE_REAL_NAME.value());
        String name = nicked && mayKnow ? text("chat.protection.notice.nicked", offender.shownName(), offender.realName())
                : text("chat.protection.notice.player", offender.shownName());
        String target = mayKnow ? offender.realName() : offender.shownName();
        String line = text("chat.protection.notice.line",
                MessageService.markup(server == null ? "" : text("chat.protection.notice.server", server)),
                MessageService.markup(name),
                MessageService.markup(text("chat.protection.rule." + notice.rule().id() + ".name")),
                MessageService.markup(text("chat.protection.reaction." + notice.reaction().id() + ".done")),
                MessageService.markup(notice.surface() == Surface.CHAT ? "" : text("chat.protection.notice.surface", MessageService.markup(
                        text("chat.protection.surface." + notice.surface().id())))),
                notice.text());
        return ComponentMessages.render(line + button(viewer, "moderate", "chat.protection.notice.mute", target)
                + button(viewer, "player", "chat.protection.notice.profile", target));
    }

    /** A button that runs {@code command}, if there is such a command (its module may be off) and the viewer may use it. */
    private String button(Player viewer, String command, String key, String target) {
        Optional<AdminCommand> found = commands.find(command);
        return found.isPresent() && viewer.hasPermission(found.get().permission().value()) ? " " + text(key, target) : "";
    }

    private String text(String key, Object... args) {
        return messages.get(MessageKey.of(key), args);
    }
}
