package dev.universaladmin.modules.moderation.action;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.moderation.ModerationFormat;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentNumbers;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The success messages of the moderation actions - what a staff member reads
 * after a ban, mute or warning, from a command or the GUI alike: who, why,
 * how long, and the id {@code /admin history} and {@code /admin unwarn} use.
 * Who is what the staff member may know, see {@link ActionContext#nameFor}.
 */
public final class ModerationResults {

    /** In the metadata of a result: the player stays banned, muted or frozen because of another punishment. */
    private static final String OTHERS_IN_FORCE = "others-in-force";
    /** More than that nobody reads. */
    private static final int OTHERS_SHOWN = 5;

    private ModerationResults() {
    }

    /** {@code moderation.result.<type>} with (name, reason, remaining duration, id). */
    static ActionResult<Punishment> issued(ActionContext context, Punishment punishment) {
        String key = switch (punishment.type()) {
            case KICK -> "kick";
            case BAN -> "ban";
            case TEMP_BAN -> "tempban";
            case IP_BAN -> punishment.expiresAt() == null ? "ipban" : "ipban-temp";
            case MUTE -> "mute" + kindSuffix(punishment);
            case TEMP_MUTE -> "tempmute" + kindSuffix(punishment);
            case WARN -> "warn";
            case FREEZE -> "freeze";
        };
        Object reason = punishment.reason() == null || punishment.reason().isBlank()
                ? MessageKey.of("common.none") : punishment.reason();
        String remaining = punishment.expiresAt() == null ? "" : DurationParser.formatRemaining(punishment.expiresAt());
        return ActionResult.success(punishment, MessageKey.of("moderation.result." + key),
                name(context, punishment), reason, remaining, Long.toString(punishment.id()));
    }

    /** {@code "-chat"}/{@code "-voice"} for a chat- or voice-only mute, empty for a full one - the key suffix of results and announcements. */
    static String kindSuffix(Punishment punishment) {
        return switch (punishment.muteKind()) {
            case CHAT -> "-chat";
            case VOICE -> "-voice";
            case FULL -> "";
        };
    }

    /** {@code key} with (name, number of lifted punishments). */
    static ActionResult<List<Punishment>> lifted(ActionContext context, List<Punishment> revoked, String key) {
        return ActionResult.success(revoked, MessageKey.of(key), name(context, revoked.get(0)), Integer.toString(revoked.size()));
    }

    /**
     * {@link #lifted} for a single one. If the player stays banned (muted,
     * frozen) because of {@code others}, it is {@code key-others} with
     * (name, number of the lifted one, numbers of the others).
     */
    static ActionResult<List<Punishment>> liftedOne(
            ActionContext context, Punishment revoked, List<Punishment> others, String key) {
        if (others.isEmpty()) {
            return lifted(context, List.of(revoked), key);
        }
        String numbers = others.stream().limit(OTHERS_SHOWN).map(PunishmentNumbers::link).collect(Collectors.joining(", "))
                + (others.size() > OTHERS_SHOWN ? ", ..." : "");
        return new ActionResult.Success<>(List.of(revoked), Map.of(OTHERS_IN_FORCE, true), MessageKey.of(key + "-others"),
                List.of(name(context, revoked), Long.toString(revoked.id()), MessageService.markup(numbers)));
    }

    /** An IP ban without a player is called like its address, and not everybody who lifts one may see addresses. */
    static Object name(ActionContext context, Punishment punishment) {
        return punishment.withoutPlayer() ? ModerationFormat.IP_ADDRESS
                : context.nameFor(punishment.targetId(), punishment.targetLastKnownName());
    }

    /** Whether {@code lifted} ended one punishment while another one of that kind goes on. */
    public static boolean othersInForce(ActionResult.Success<?> lifted) {
        return lifted.metadata().containsKey(OTHERS_IN_FORCE);
    }

    /** The coloured ON/OFF label for a toggle's message. */
    static MessageKey status(boolean on) {
        return MessageKey.of(on ? "moderation.gui.status.on" : "moderation.gui.status.off");
    }
}
