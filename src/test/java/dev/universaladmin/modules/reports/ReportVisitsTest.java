package dev.universaladmin.modules.reports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionEvent;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.ActorType;
import dev.universaladmin.action.Source;
import dev.universaladmin.modules.moderation.action.ModerationActionIds;
import dev.universaladmin.permission.PermissionNode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReportVisitsTest {

    private static final UUID MOD = UUID.randomUUID();

    private final Clock clock = mock(Clock.class);
    private final ActionRegistry actions = new ActionRegistry();
    private final ReportVisits visits = new ReportVisits(actions, clock);
    private final Report report = ReportQueueTest.report(9, 0, null);
    private final ActionResult.Success<Void> muted = (ActionResult.Success<Void>) ActionResult.<Void>success(null);

    ReportVisitsTest() {
        for (ActionId id : List.of(ModerationActionIds.MUTE, ModerationActionIds.UNMUTE)) {
            @SuppressWarnings("unchecked")
            Action<UUID, Void> action = mock(Action.class);
            when(action.id()).thenReturn(id);
            actions.register(ActionDefinition.builder(action).permission(PermissionNode.core("test")).module("test")
                    .target(player -> Optional.of(ActionTarget.player(player, "Somebody"))).build());
        }
        at(0);
    }

    @Test
    void afterAPunishmentTheReportAsksOnce() {
        visits.opened(MOD, report);
        punish(ModerationActionIds.MUTE, report.targetId());

        assertEquals(Optional.of(muted), visits.takePunishment(MOD, 9));
        assertEquals(Optional.empty(), visits.takePunishment(MOD, 9));
    }

    @Test
    void whatIsNoAnswerToThisReportDoesNotCount() {
        visits.opened(MOD, report);
        punish(ModerationActionIds.UNMUTE, report.targetId());
        punish(ModerationActionIds.MUTE, UUID.randomUUID());
        assertEquals(Optional.empty(), visits.takePunishment(MOD, 9));

        punish(ModerationActionIds.MUTE, report.targetId());
        assertEquals(Optional.empty(), visits.takePunishment(MOD, 10));
        assertEquals(Optional.empty(), visits.takePunishment(UUID.randomUUID(), 9));
        at(31);
        assertEquals(Optional.empty(), visits.takePunishment(MOD, 9));
    }

    /** Opened again to look something up, after the punishment and before the question. */
    @Test
    void openingTheSameReportAgainKeepsThePunishment() {
        visits.opened(MOD, report);
        punish(ModerationActionIds.MUTE, report.targetId());
        visits.opened(MOD, report);

        assertEquals(Optional.of(muted), visits.takePunishment(MOD, 9));
    }

    @Test
    void theProfileLeadsBackWhileTheReportIsOpen() {
        visits.opened(MOD, report);
        assertEquals(Optional.of(9L), visits.reportAbout(MOD, report.targetId()));
        assertEquals(Optional.empty(), visits.reportAbout(MOD, UUID.randomUUID()));

        visits.opened(MOD, report.close(ReportStatus.RESOLVED, MOD, "Mod", null, clock.instant()));
        assertEquals(Optional.empty(), visits.reportAbout(MOD, report.targetId()));
    }

    /** The ids are written out, this module must not know the other one's classes. */
    @Test
    void theIdsAreThoseOfTheModerationModule() {
        assertEquals(Set.of(ModerationActionIds.WARN, ModerationActionIds.MUTE, ModerationActionIds.TEMP_MUTE, ModerationActionIds.KICK,
                ModerationActionIds.BAN, ModerationActionIds.TEMP_BAN, ModerationActionIds.IP_BAN, ModerationActionIds.PUNISH), ReportVisits.PUNISHMENTS);
    }

    private void punish(ActionId id, UUID player) {
        visits.onActionEvent(new ActionEvent.Executed<>(id, new ActionContext(new Actor(ActorType.PLAYER, MOD, "Mod", permission -> true), Source.GUI), player, muted));
    }

    private void at(long minutes) {
        when(clock.instant()).thenReturn(Instant.parse("2026-12-28T08:00:00Z").plus(Duration.ofMinutes(minutes)));
    }
}
