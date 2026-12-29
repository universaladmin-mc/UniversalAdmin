package dev.universaladmin.modules.moderation.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.modules.moderation.PunishmentQuery;
import dev.universaladmin.modules.moderation.PunishmentService;
import dev.universaladmin.modules.moderation.PunishmentType;
import java.util.EnumSet;
import java.util.Set;

/**
 * What the punishment list shows - every part can be combined with the
 * others.
 *
 * @param player whose punishments, {@code null} for everybody's
 * @param staff  issued by whom, {@code null} for anybody
 * @param text   what is searched for, {@code null} for nothing
 */
record PunishmentFilter(Kind kind, PlayerRef player, PlayerRef staff, Standing standing, String text) {

    enum Kind {
        ALL(null),
        WARNINGS(Set.of(PunishmentType.WARN)),
        MUTES(PunishmentService.MUTES),
        KICKS(Set.of(PunishmentType.KICK)),
        BANS(PunishmentService.BANS),
        FREEZES(Set.of(PunishmentType.FREEZE));

        private final Set<PunishmentType> types;

        Kind(Set<PunishmentType> types) {
            this.types = types;
        }
    }

    enum Standing {
        ANY, IN_FORCE, OVER
    }

    /** Everything there ever was, newest first. */
    static final PunishmentFilter NONE = new PunishmentFilter(Kind.ALL, null, null, Standing.ANY, null);

    /** What holds somebody back right now. A warning does not, however long it counts. */
    private static final Set<PunishmentType> HOLDING = EnumSet.complementOf(EnumSet.of(PunishmentType.WARN, PunishmentType.KICK));

    PunishmentQuery query(int limit, int offset) {
        return new PunishmentQuery(player == null ? null : player.id(), staff == null ? null : staff.id(),
                kind == Kind.ALL && standing == Standing.IN_FORCE ? HOLDING : kind.types,
                standing == Standing.ANY ? null : standing == Standing.IN_FORCE, text, limit, offset);
    }

    boolean onlyWarningsInForceOfOnePlayer() {
        return player != null && kind == Kind.WARNINGS && standing == Standing.IN_FORCE;
    }

    PunishmentFilter of(Kind only) {
        return new PunishmentFilter(only, player, staff, standing, text);
    }

    PunishmentFilter about(PlayerRef only) {
        return new PunishmentFilter(kind, only, staff, standing, text);
    }

    PunishmentFilter by(PlayerRef only) {
        return new PunishmentFilter(kind, player, only, standing, text);
    }

    PunishmentFilter standing(Standing only) {
        return new PunishmentFilter(kind, player, staff, only, text);
    }

    PunishmentFilter searching(String typed) {
        return new PunishmentFilter(kind, player, staff, standing, typed == null || typed.isBlank() ? null : typed.trim());
    }
}
