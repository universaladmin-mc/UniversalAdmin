package dev.universaladmin.modules.moderation;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;

/**
 * The number of a punishment, as players and staff see it: its
 * {@link Punishment#id()}, which is unique in the network and never used
 * again (ADR 0040).
 *
 * <p>It is always added to a text and never a value in it: a server that has
 * a ban text of its own in {@code lang/} would not show it otherwise.
 */
public final class PunishmentNumbers {

    private PunishmentNumbers() {
    }

    /** {@code " #1234"} to go behind the name of a punishment in a menu, empty for one that is not saved. */
    public static String suffix(Punishment punishment) {
        return punishment.id() == 0 ? "" : " #" + punishment.id();
    }

    /** {@link #suffix} for the chat of staff: a click shows everything about the punishment. */
    public static Component forStaff(Punishment punishment, MessageService messages) {
        return numbered("moderation.number", punishment, messages);
    }

    /** {@code #1234} inside a text for staff, as MiniMessage: a click shows everything about the punishment. */
    public static String link(Punishment punishment) {
        return "<click:run_command:'/admin punishment %1$d'><white>#%1$d</white></click>".formatted(punishment.id());
    }

    /** The line with the number below what a player is told about their punishment; empty for a freeze, which nobody appeals. */
    static Component forPlayer(Punishment punishment, MessageService messages) {
        return switch (punishment.type()) {
            case BAN, TEMP_BAN, IP_BAN -> numberedScreen("moderation.enforcement.number.ban", punishment, messages);
            case KICK -> numberedScreen("moderation.enforcement.number.kick", punishment, messages);
            case MUTE, TEMP_MUTE -> numbered("moderation.enforcement.number.mute", punishment, messages);
            case WARN -> numbered("moderation.enforcement.number.warn", punishment, messages);
            case FREEZE -> Component.empty();
        };
    }

    private static Component numbered(String key, Punishment punishment, MessageService messages) {
        return punishment.id() == 0 ? Component.empty() : ComponentMessages.render(text(key, punishment, messages));
    }

    private static Component numberedScreen(String key, Punishment punishment, MessageService messages) {
        return punishment.id() == 0 ? Component.empty() : ComponentMessages.renderScreen(text(key, punishment, messages));
    }

    private static String text(String key, Punishment punishment, MessageService messages) {
        return messages.get(MessageKey.of(key), Long.toString(punishment.id()));
    }

    /** The numbers of the punishments an action issued or lifted, for its audit entry. */
    static AuditDetails audited(ActionResult<?> result) {
        List<Punishment> punishments = result instanceof ActionResult.Success<?> success ? in(success.value()) : List.of();
        return punishments.isEmpty() ? AuditDetails.EMPTY
                : AuditDetails.builder().metadata(Map.of(AuditDetails.NUMBER, punishments.stream()
                        .map(punishment -> Long.toString(punishment.id())).collect(Collectors.joining(",")))).build();
    }

    /** The punishments in what an action returned: the one it issued, or all it lifted. */
    static List<Punishment> in(Object value) {
        Stream<?> values = value instanceof Collection<?> several ? several.stream() : Stream.ofNullable(value);
        return values.filter(Punishment.class::isInstance).map(Punishment.class::cast).toList();
    }
}
