package dev.universaladmin.doctor;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.scheduler.TaskScheduler;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;

/** What {@code /admin doctor} and its menu page do. Both only look at the server. */
final class DoctorActions {

    static final ActionId RUN = ActionId.core("doctor.run");
    static final ActionId REPORT = ActionId.core("doctor.report");

    private DoctorActions() {
    }

    /** Runs every check - off the main thread, because it waits for all of them. */
    record Run(TaskScheduler scheduler, DoctorService doctor) implements Action<Void, DoctorReport> {

        @Override
        public ActionId id() {
            return RUN;
        }

        @Override
        public CompletableFuture<ActionResult<DoctorReport>> execute(ActionContext context, Void input) {
            return scheduler.supplyAsync(() -> ActionResult.success(doctor.examine()));
        }
    }

    /** Writes the {@link DoctorReportFile}. @param file writes it and says where it is */
    record Report(TaskScheduler scheduler, Callable<Path> file) implements Action<Void, Void> {

        @Override
        public ActionId id() {
            return REPORT;
        }

        @Override
        public CompletableFuture<ActionResult<Void>> execute(ActionContext context, Void input) {
            return scheduler.supplyAsync(() -> {
                try {
                    String written = file.call().toString().replace('\\', '/');
                    return ActionResult.<Void>success(null, MessageKey.of("doctor.report.written"), written);
                } catch (CancellationException e) {
                    return ActionResult.<Void>failure(FailureReason.CONFLICT, MessageKey.of("doctor.report.stopping"));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return ActionResult.<Void>internalError(e);
                } catch (Exception e) {
                    return ActionResult.<Void>internalError(e);
                }
            });
        }
    }
}
