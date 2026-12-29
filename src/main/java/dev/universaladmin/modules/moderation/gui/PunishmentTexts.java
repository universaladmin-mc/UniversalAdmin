package dev.universaladmin.modules.moderation.gui;

import dev.universaladmin.gui.AndMore;
import dev.universaladmin.gui.GuiLore;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.Dates;
import dev.universaladmin.localization.Durations;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.moderation.ModerationFormat;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentState;
import dev.universaladmin.modules.moderation.PunishmentType;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;

/** How a punishment reads in the menus - the same on every page that shows one. */
final class PunishmentTexts {

    /** Somebody may have fifty warnings; the list of punishments has them all. */
    private static final int IN_FORCE_SHOWN = 5;

    private PunishmentTexts() {
    }

    /** What it was, and for how long: "Mute for 1 day (chat only)", "Ban for ever", "Warning". */
    static String name(Punishment punishment, MessageService messages) {
        String type = messages.get(MessageKey.of("moderation.type." + switch (punishment.type()) {
            case WARN -> "warn";
            case KICK -> "kick";
            case FREEZE -> "freeze";
            case BAN, TEMP_BAN -> "ban";
            case IP_BAN -> "ip-ban";
            case MUTE, TEMP_MUTE -> "mute";
        }));
        boolean lasts = switch (punishment.type()) {
            case WARN, KICK, FREEZE -> false;
            case BAN, TEMP_BAN, IP_BAN, MUTE, TEMP_MUTE -> true;
        };
        if (lasts) {
            type = punishment.permanent() ? messages.get(MessageKey.of("moderation.gui.punishment.for-ever"), type)
                    : messages.get(MessageKey.of("moderation.gui.punishment.for"), type, Durations.left(messages, length(punishment)));
        }
        return type + ModerationFormat.muteKindNote(punishment, messages);
    }

    /** To the minute: a duration counted from a moment before the punishment was saved is not "23 hours 59 minutes". */
    private static Duration length(Punishment punishment) {
        long seconds = Duration.between(punishment.createdAt(), punishment.expiresAt()).toSeconds();
        return seconds < 60 ? Duration.ofSeconds(Math.max(1, seconds)) : Duration.ofMinutes(Math.round(seconds / 60.0));
    }

    static String reason(Punishment punishment, MessageService messages) {
        return punishment.reason() == null || punishment.reason().isBlank()
                ? messages.get(MessageKey.of("common.none")) : punishment.reason();
    }

    /**
     * What is in force, for the tooltip of one icon: what holds the player
     * back first, then the warnings, the newest of each at the top.
     */
    static List<Component> inForce(Collection<Punishment> punishments, MessageService messages) {
        List<Component> lines = new ArrayList<>();
        punishments.stream().sorted(Comparator.comparing((Punishment punishment) -> punishment.type() == PunishmentType.WARN)
                        .thenComparing(Punishment::createdAt, Comparator.reverseOrder()))
                .limit(IN_FORCE_SHOWN).forEach(punishment -> lines.addAll(GuiLore.wrap(text(messages, "moderation.gui.moderate.lift-lore",
                        name(punishment, messages), reason(punishment, messages), punishment.actorName()))));
        lines.addAll(AndMore.line(messages, punishments.size(), IN_FORCE_SHOWN));
        return lines;
    }

    /** What became of it, e.g. "In force, 2 days 6 hours left" or "Lifted by Mia, 24.12.2026 18:30"; empty for a kick. */
    static Component state(Punishment punishment, MessageService messages, Instant now) {
        return switch (PunishmentState.of(punishment, now)) {
            case MOMENTARY -> Component.empty();
            case IN_FORCE -> {
                if (punishment.type() == PunishmentType.WARN) {
                    yield text(messages, "moderation.gui.punishment.state.counts");
                }
                if (punishment.permanent()) {
                    yield text(messages, "moderation.gui.punishment.state.in-force");
                }
                yield text(messages, "moderation.gui.punishment.state.in-force-left",
                        Durations.left(messages, Duration.between(now, punishment.expiresAt())));
            }
            case LIFTED -> text(messages, punishment.type() == PunishmentType.WARN
                            ? "moderation.gui.punishment.state.taken-back" : "moderation.gui.punishment.state.lifted",
                    punishment.revokedBy() == null ? "?" : punishment.revokedBy(), Dates.dateTime(messages, punishment.revokedAt()));
            case EXPIRED -> text(messages, "moderation.gui.punishment.state.expired", Dates.dateTime(messages, punishment.expiresAt()));
            case OVER -> text(messages, "moderation.gui.punishment.state.over");
        };
    }

    /** {@link #state} as lines of a hover text; none for a kick. */
    static List<Component> stateLines(Punishment punishment, MessageService messages, Instant now) {
        return punishment.type() == PunishmentType.KICK ? List.of() : GuiLore.wrap(state(punishment, messages, now));
    }

    /** Red while it is in force, grey once it is over. */
    static NamedTextColor colour(Punishment punishment, Instant now) {
        return PunishmentState.of(punishment, now) != PunishmentState.IN_FORCE ? NamedTextColor.GRAY
                : punishment.type() == PunishmentType.WARN ? NamedTextColor.YELLOW : NamedTextColor.RED;
    }

    static Material material(PunishmentType type) {
        return switch (type) {
            case KICK -> PunishKind.KICK.material();
            case BAN, TEMP_BAN -> PunishKind.BAN.material();
            case IP_BAN -> PunishKind.IP_BAN.material();
            case MUTE, TEMP_MUTE -> PunishKind.MUTE.material();
            case WARN -> PunishKind.WARN.material();
            case FREEZE -> PunishKind.FREEZE.material();
        };
    }

    private static Component text(MessageService messages, String key, Object... args) {
        return ComponentMessages.render(messages.get(MessageKey.of(key), args));
    }
}
