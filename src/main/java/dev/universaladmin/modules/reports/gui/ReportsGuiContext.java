package dev.universaladmin.modules.reports.gui;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.PlayerMenuRegistry;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.Durations;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.reports.Report;
import dev.universaladmin.modules.reports.ReportCommentRepository;
import dev.universaladmin.modules.reports.ReportService;
import dev.universaladmin.modules.reports.ReportVisits;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.time.Instant;
import net.kyori.adventure.text.Component;

/** What every Reports page needs. */
public record ReportsGuiContext(
        GuiFramework framework,
        MessageService messages,
        TaskScheduler scheduler,
        ActionExecutor actionExecutor,
        SettingsService settings,
        ReportService reports,
        ReportCommentRepository comments,
        ReportVisits visits,
        PlayerMenuRegistry playerMenu,
        NetworkService network,
        ServiceRegistry services) {

    /** "5m", "3h 2m": how long ago that was. */
    String ago(Instant then) {
        return Durations.brief(messages, Duration.between(then, Instant.now()));
    }

    /** "open for 11h", "Jonas_Mod, for 3h", "resolved" - behind the name of a report or on its own. */
    Component state(Report report) {
        return switch (report.status()) {
            case OPEN -> text("reports.gui.state.open", ago(report.createdAt()));
            case CLAIMED -> text("reports.gui.state.claimed", report.handlerName(), ago(report.updatedAt()));
            case RESOLVED -> text("reports.gui.state.resolved", report.handlerName());
            case REJECTED -> text("reports.gui.state.rejected", report.handlerName());
        };
    }

    Component text(String key, Object... args) {
        return ComponentMessages.render(messages.get(MessageKey.of(key), args));
    }
}
