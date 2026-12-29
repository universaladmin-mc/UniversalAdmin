package dev.universaladmin.modules.ranks;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionGuard;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.ActorType;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.status.Nicks;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Nobody acts against somebody of the same or a higher rank. The rules, in
 * full (ADR 0036):
 *
 * <ul>
 *   <li>Who has no standing is not protected, whoever acts.</li>
 *   <li>Operators are protected from everybody below them, unless
 *       {@code ranks.protect-operators} is off - but not from each other, as
 *       long as neither has a rank.</li>
 *   <li>A rank somebody was given counts, whatever else they are on whichever
 *       server ({@link Standing#WEIGHT}).</li>
 *   <li>What somebody of a higher rank imposed is not lifted either. The same
 *       rank may, or nobody could correct a colleague. Between people without
 *       a rank nothing changes here: an operator's ban can be lifted as
 *       before.</li>
 *   <li>Somebody on Discord counts as a helper, unless one of their roles is
 *       mapped to a rank.</li>
 * </ul>
 */
public final class RankGuard implements ActionGuard {

    private final StaffDirectory staff;
    private final SettingsService settings;
    private final NetworkService network;
    private final Supplier<Optional<Nicks>> nicks;

    RankGuard(StaffDirectory staff, SettingsService settings, NetworkService network, Supplier<Optional<Nicks>> nicks) {
        this.staff = staff;
        this.settings = settings;
        this.network = network;
        this.nicks = nicks;
    }

    /** @param ranked {@code false} for somebody who only counts as if they had it */
    private record ActorStanding(Standing standing, boolean ranked) {
    }

    @Override
    public Optional<ValidationError> check(ActionContext context, ActionId action, ActionTarget player) {
        Optional<UUID> target = idOf(player);
        if (target.isEmpty() || target.get().equals(context.actor().playerId())) {
            return Optional.empty();
        }
        if (!staff.certain(target.get())) {
            return Optional.of(ValidationError.of(FailureReason.CONFLICT, MessageKey.of("ranks.refused.loading")));
        }
        Standing other = protectedStanding(target.get());
        if (other == Standing.NONE) {
            return Optional.empty();
        }
        ActorStanding own = standingOf(context.actor());
        if (own.standing().level() > other.level() || equallyPowerful(own.standing(), other)) {
            return Optional.empty();
        }
        String reason = own.standing().level() == other.level() ? "ranks.refused.equal"
                : other == Standing.OPERATOR && !own.ranked() ? "ranks.refused.operator" : "ranks.refused.higher";
        return Optional.of(ValidationError.of(FailureReason.NOT_PERMITTED, MessageKey.of(reason), nameOf(context.actor(), target.get(), player)));
    }

    @Override
    public Optional<ValidationError> checkUndo(ActionContext context, ActionId action, ActionTarget issuer) {
        Optional<UUID> id = idOf(issuer);
        if (id.isEmpty() || id.get().equals(context.actor().playerId())) {
            return Optional.empty();
        }
        if (!staff.certain(id.get())) {
            return Optional.of(ValidationError.of(FailureReason.CONFLICT, MessageKey.of("ranks.refused.loading")));
        }
        Standing other = protectedStanding(id.get());
        if (other == Standing.NONE) {
            return Optional.empty();
        }
        ActorStanding own = standingOf(context.actor());
        if (own.standing().level() >= other.level() || !own.ranked() && !other.ranked()) {
            return Optional.empty();
        }
        // Also if they play under a nick now: by whom it is, is written next to what they decided, with this name.
        return Optional.of(ValidationError.of(FailureReason.NOT_PERMITTED, MessageKey.of("ranks.refused.undo"), nameOf(id.get(), issuer)));
    }

    /** Two operators, or whoever has every permission: as before there were ranks. */
    private static boolean equallyPowerful(Standing own, Standing other) {
        return own.level() == other.level() && !own.ranked() && !other.ranked();
    }

    private Standing protectedStanding(UUID player) {
        Standing standing = staff.standing(player);
        boolean withoutRank = standing == Standing.OPERATOR || standing == Standing.ALL_PERMISSIONS;
        return withoutRank && !settings.get(RanksSettings.PROTECT_OPERATORS) ? Standing.NONE : standing;
    }

    private ActorStanding standingOf(Actor actor) {
        if (actor.type() == ActorType.PLAYER && actor.playerId() != null) {
            Standing standing = staff.standingHere(actor.playerId());
            return new ActorStanding(standing, standing.ranked());
        }
        // Discord, later the web panel: a role with the permission * is no rank.
        Standing mapped = actor.hasPermission(Standing.WILDCARD_PROBE) ? Standing.NONE : Standing.rankOf(actor::hasPermission);
        return mapped == Standing.NONE ? new ActorStanding(Standing.HELPER, false) : new ActorStanding(mapped, true);
    }

    /** Moving somebody through the network is the one thing done to a name alone. */
    private Optional<UUID> idOf(ActionTarget player) {
        if (player.playerId() != null) {
            return Optional.of(player.playerId());
        }
        String name = player.displayName();
        return name == null ? Optional.empty() : network.player(name).map(NetworkPlayer::id).or(() -> staff.byName(name));
    }

    /**
     * Trying to kick somebody must not tell who hides behind a nick: whether
     * they were found by the nick or by the real name, the answer has neither.
     */
    private Object nameOf(Actor actor, UUID player, ActionTarget target) {
        boolean hidden = nicks.get().flatMap(known -> known.nick(player)).isPresent() && !actor.hasPermission(Nicks.SEE_REAL_NAME);
        return hidden ? MessageKey.of("ranks.refused.somebody") : nameOf(player, target);
    }

    private static String nameOf(UUID player, ActionTarget target) {
        return target.displayName() != null ? target.displayName() : PlayerNames.of(player);
    }
}
