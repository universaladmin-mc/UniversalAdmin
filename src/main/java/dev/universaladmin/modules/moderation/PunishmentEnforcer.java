package dev.universaladmin.modules.moderation;

import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.settings.SettingsService;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Makes a punishment take effect on the punished player, if they are on this
 * server: the ban screen, the kick, the "you are muted" notice, the freeze.
 * Used right after a punishment is issued here, and - in network mode - when
 * another server reports one for a player who is here (see
 * {@link NetworkModerationBridge}).
 *
 * <p>Bans and kicks go through {@link NetworkService#disconnect}: behind a
 * proxy a plain kick would only move the player to the fallback server.
 * Main thread only.
 */
public final class PunishmentEnforcer {

    private final MessageService messages;
    private final SettingsService settings;
    private final NetworkService network;
    private final FreezeRuntimeState freezeState;
    private final Consumer<Punishment> warned;

    public PunishmentEnforcer(MessageService messages, SettingsService settings, NetworkService network, FreezeRuntimeState freezeState) {
        this(messages, settings, network, freezeState, warning -> { });
    }

    /** @param warned told about every warning its player was shown right away - {@link WarningNotices#told} */
    PunishmentEnforcer(MessageService messages, SettingsService settings, NetworkService network, FreezeRuntimeState freezeState,
            Consumer<Punishment> warned) {
        this.messages = messages;
        this.settings = settings;
        this.network = network;
        this.freezeState = freezeState;
        this.warned = warned;
    }

    /** Applies {@code punishment} to its target if they are online here. */
    public void enforce(Punishment punishment) {
        if (punishment.type() == PunishmentType.FREEZE) {
            freezeState.freeze(punishment.targetId(), punishment.actorName(), punishment.createdAt());
        }
        if (punishment.type() == PunishmentType.IP_BAN) {
            disconnectAddress(punishment);
            return;
        }
        Player target = Bukkit.getPlayer(punishment.targetId());
        if (target == null) {
            return;
        }
        // What the target sees, in their language - not the language of the staff member punishing them.
        LocaleScope.run(messages.localeOf(target), () -> notify(target, punishment));
        if (punishment.type() == PunishmentType.WARN) {
            warned.accept(punishment);
        }
    }

    /**
     * An IP ban is about the address: everyone playing from it goes, not only
     * the player it was issued through. Except who issued it - that is a test
     * or the same household, and nobody means to throw themselves out.
     */
    private void disconnectAddress(Punishment ban) {
        for (Player player : List.copyOf(Bukkit.getOnlinePlayers())) {
            UUID id = player.getUniqueId();
            if (id.equals(ban.targetId()) || (!id.equals(ban.actorId()) && ban.targetIp() != null && ban.targetIp().equals(addressOf(player)))) {
                LocaleScope.run(messages.localeOf(player), () -> network.disconnect(player, banScreen(ban)));
            }
        }
    }

    /** The address {@code player} plays from, as an IP ban stores it; {@code null} if there is none. */
    public static String addressOf(Player player) {
        InetSocketAddress address = player.getAddress();
        return address == null || address.getAddress() == null ? null : address.getAddress().getHostAddress();
    }

    private void notify(Player target, Punishment punishment) {
        switch (punishment.type()) {
            case KICK -> network.disconnect(target, kickScreen(punishment));
            case BAN, TEMP_BAN, IP_BAN -> network.disconnect(target, banScreen(punishment));
            case MUTE, TEMP_MUTE -> target.sendMessage(muteNotice(punishment));
            case WARN -> target.sendMessage(numbered(render("moderation.enforcement.warned", reason(punishment)), punishment));
            case FREEZE -> {
                if (settings.get(ModerationSettings.FREEZE_BLOCK_MOVEMENT)) {
                    // A boat or horse would carry them on.
                    target.leaveVehicle();
                }
                target.sendMessage(render("moderation.enforcement.frozen", reason(punishment)));
            }
        }
    }

    /** Undoes what lifting {@code punishment} undoes for a player here - today: the freeze. */
    public void lift(Punishment punishment) {
        if (punishment.type() == PunishmentType.FREEZE) {
            freezeState.setFrozen(punishment.targetId(), false);
        }
    }

    /** The screen a banned player sees - on the kick and when trying to join. */
    public Component banScreen(Punishment punishment) {
        Component text = punishment.permanent()
                ? renderScreen("moderation.enforcement.banned-permanent", reason(punishment))
                : renderScreen("moderation.enforcement.banned-temp", reason(punishment), expiry(punishment));
        return Component.textOfChildren(numbered(text, punishment), extraLine());
    }

    /** What the owner has to say on the ban screen, e.g. where to appeal ({@link ModerationSettings#BAN_SCREEN_EXTRA_LINE}). */
    private Component extraLine() {
        String line = settings.get(ModerationSettings.BAN_SCREEN_EXTRA_LINE);
        // Typed into the settings menu, a line break is a backslash and an n.
        return line == null || line.isBlank() ? Component.empty()
                : Component.textOfChildren(Component.newline(), ComponentMessages.renderScreen(line.replace("\\n", "\n")));
    }

    /** {@link #muteNotice} in {@code player}'s language. */
    public Component muteNoticeFor(Player player, Punishment punishment) {
        return LocaleScope.call(messages.localeOf(player), () -> muteNotice(punishment));
    }

    /** The notice a muted player gets - when muted and on every blocked message; it says where the mute applies. */
    public Component muteNotice(Punishment punishment) {
        String prefix = switch (punishment.muteKind()) {
            case CHAT -> "moderation.enforcement.chat-muted";
            case VOICE -> "moderation.enforcement.voice-muted";
            case FULL -> "moderation.enforcement.muted";
        };
        return numbered(punishment.permanent()
                ? render(prefix + "-permanent", reason(punishment))
                : render(prefix + "-temp", reason(punishment), expiry(punishment)), punishment);
    }

    private Component kickScreen(Punishment punishment) {
        return numbered(renderScreen("moderation.enforcement.kicked", reason(punishment)), punishment);
    }

    /** {@code text} with the number of the punishment below it, to ask the staff about it. */
    private Component numbered(Component text, Punishment punishment) {
        return Component.textOfChildren(text, PunishmentNumbers.forPlayer(punishment, messages));
    }

    private String expiry(Punishment punishment) {
        return ModerationFormat.expiry(punishment.expiresAt(), settings, messages);
    }

    private String reason(Punishment punishment) {
        return punishment.reason() == null || punishment.reason().isBlank()
                ? messages.get(MessageKey.of("moderation.enforcement.no-reason"))
                : punishment.reason();
    }

    private Component render(String key, Object... args) {
        return ComponentMessages.render(messages.get(MessageKey.of(key), args));
    }

    private Component renderScreen(String key, Object... args) {
        return ComponentMessages.renderScreen(messages.get(MessageKey.of(key), args));
    }
}
