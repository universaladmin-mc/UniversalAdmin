package dev.universaladmin.modules.reports.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.modules.reports.Report;
import dev.universaladmin.modules.reports.ReportService;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.network.NetworkService.ArrivalTarget;
import dev.universaladmin.permission.PermissionEvaluator;
import dev.universaladmin.scheduler.ImmediateScheduler;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class TeleportToReportActionTest {

    /** The list of players still has them on the server they were on. */
    @Test
    void staffGoToTheServerTheReportedPlayerIsOnNow() {
        UUID staffId = UUID.randomUUID();
        UUID griefer = UUID.randomUUID();
        Report report = Report.open(UUID.randomUUID(), "Steve", griefer, "Griefer", "griefing", null, null, null, null, null, Instant.now()).withId(7);
        ReportService reports = mock(ReportService.class);
        when(reports.find(7L)).thenReturn(CompletableFuture.completedFuture(Optional.of(report)));
        NetworkService network = mock(NetworkService.class);
        when(network.player(griefer)).thenReturn(Optional.of(new NetworkPlayer(griefer, "Griefer", "lobby", Instant.now())));
        when(network.locate(griefer)).thenReturn(CompletableFuture.completedFuture(
                Optional.of(new NetworkPlayer(griefer, "Griefer", "survival", Instant.now()))));
        when(network.sendTo(any(), any(), any())).thenReturn(CompletableFuture.completedFuture(true));
        Player staff = mock(Player.class);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(staffId)).thenReturn(staff);
            ActionResult<Void> result = new TeleportToReportAction(reports, new ImmediateScheduler(), network).execute(
                    new ActionContext(Actor.player(staffId, "Mod", PermissionEvaluator.allowAll()), Source.GUI),
                    new TeleportToReportAction.Input(7, true)).join();
            assertEquals("reports.teleported-remote", assertInstanceOf(ActionResult.Success.class, result).messageKey().value());
        }

        verify(network).sendTo(staff, "survival", new ArrivalTarget.ToPlayer(griefer));
    }
}
