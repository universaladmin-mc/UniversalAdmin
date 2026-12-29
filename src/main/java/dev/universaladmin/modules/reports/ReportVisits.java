package dev.universaladmin.modules.reports;

import dev.universaladmin.action.ActionEvent;
import dev.universaladmin.action.ActionEventListener;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which open report each staff member looked at last, and whether they
 * punished the reported player since: then the report can offer to be closed,
 * and the player's profile leads back to it.
 */
public final class ReportVisits implements ActionEventListener {

    /** What counts as the answer to a report. Known by its id only, the actions are the Moderation module's. */
    static final Set<ActionId> PUNISHMENTS = Set.of(
            ActionId.core("moderation.warn"), ActionId.core("moderation.mute"), ActionId.core("moderation.tempmute"),
            ActionId.core("moderation.kick"), ActionId.core("moderation.ban"), ActionId.core("moderation.tempban"),
            ActionId.core("moderation.ipban"), ActionId.core("moderation.punish"));

    /** Whoever punishes the player hours later does so for another reason. */
    private static final Duration FRESH = Duration.ofMinutes(30);

    /** @param punishment what the punishing action said it did, {@code null} until then */
    private record Visit(long reportId, UUID targetId, Instant at, ActionResult.Success<?> punishment) {
    }

    private final ActionRegistry actions;
    private final Clock clock;
    private final Map<UUID, Visit> visits = new ConcurrentHashMap<>();

    public ReportVisits(ActionRegistry actions, Clock clock) {
        this.actions = actions;
        this.clock = clock;
    }

    /** {@code staffId} looks at {@code report}. */
    public void opened(UUID staffId, Report report) {
        visits.compute(staffId, (id, last) -> !report.status().isOpen() ? null
                : new Visit(report.id(), report.targetId(), clock.instant(),
                        last != null && last.reportId() == report.id() && fresh(last) ? last.punishment() : null));
    }

    /** The open report about {@code targetId} that {@code staffId} comes from, if any. */
    public Optional<Long> reportAbout(UUID staffId, UUID targetId) {
        return visit(staffId).filter(visit -> visit.targetId().equals(targetId)).map(Visit::reportId);
    }

    /** What {@code staffId} did to the player since they opened this report - only once, so that it is asked about once. */
    public Optional<ActionResult.Success<?>> takePunishment(UUID staffId, long reportId) {
        Optional<Visit> punished = visit(staffId).filter(visit -> visit.reportId() == reportId && visit.punishment() != null);
        punished.ifPresent(visit -> visits.replace(staffId, visit, new Visit(reportId, visit.targetId(), visit.at(), null)));
        return punished.map(Visit::punishment);
    }

    @Override
    public void onActionEvent(ActionEvent event) {
        UUID staffId = event.context().actor().playerId();
        if (staffId == null || !PUNISHMENTS.contains(event.id()) || !(event instanceof ActionEvent.Executed<?, ?> executed)) {
            return;
        }
        UUID punished = target(executed.id(), executed.input()).map(ActionTarget::playerId).orElse(null);
        visits.computeIfPresent(staffId, (id, visit) -> visit.targetId().equals(punished) && fresh(visit)
                ? new Visit(visit.reportId(), visit.targetId(), clock.instant(), executed.result()) : visit);
    }

    private Optional<ActionTarget> target(ActionId id, Object input) {
        return actions.get(id).flatMap(definition -> definition.targetExtractor().apply(input));
    }

    private Optional<Visit> visit(UUID staffId) {
        return Optional.ofNullable(visits.get(staffId)).filter(this::fresh);
    }

    private boolean fresh(Visit visit) {
        return visit.at().plus(FRESH).isAfter(clock.instant());
    }
}
