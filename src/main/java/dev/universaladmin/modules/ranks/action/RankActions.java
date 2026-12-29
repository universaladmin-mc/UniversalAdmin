package dev.universaladmin.modules.ranks.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.ranks.StaffDirectory;
import dev.universaladmin.modules.ranks.Standing;
import java.util.concurrent.CompletableFuture;

/** The one thing that can be done to a rank here - giving and taking them is up to the permission plugin. */
public final class RankActions {

    public static final ActionId FORGET = ActionId.core("ranks.forget");

    private RankActions() {
    }

    /**
     * Strikes off what is written down about somebody who lost their rank
     * while they were offline and has not been back since, or not on the
     * servers that still list it: nobody could tell them.
     */
    public static final class Forget implements Action<PlayerRef, Void> {

        private final StaffDirectory staff;

        public Forget(StaffDirectory staff) {
            this.staff = staff;
        }

        @Override
        public ActionId id() {
            return FORGET;
        }

        @Override
        public CompletableFuture<ActionResult<Void>> execute(ActionContext context, PlayerRef target) {
            if (staff.members().stream().noneMatch(member -> member.playerId().equals(target.id()))) {
                return CompletableFuture.completedFuture(ActionResult.failure(FailureReason.NOT_FOUND,
                        MessageKey.of("ranks.forget.unknown"), target.name()));
            }
            StaffDirectory.Outdated outdated = staff.outdated(target.id());
            if (outdated == StaffDirectory.Outdated.NOTHING) {
                return CompletableFuture.completedFuture(ActionResult.failure(FailureReason.CONFLICT,
                        MessageKey.of("ranks.forget.current"), target.name()));
            }
            MessageKey done = MessageKey.of(outdated == StaffDirectory.Outdated.EVERYTHING ? "ranks.forget.done" : "ranks.forget.done-others");
            return staff.forget(target.id(), outdated).thenApply(ignored -> ActionResult.success(null, done, target.name()));
        }
    }
}
