package dev.universaladmin.modules.reports;

import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.notice.NoticeSource;
import dev.universaladmin.notice.PlayerNotices;
import dev.universaladmin.settings.SettingsService;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * What came of a report, for {@link PlayerNotices}: a reporter who is gone by
 * then learns it the next time. The text names the reason they wrote, not the
 * player - the report knows the real name of somebody they only saw under a
 * nick - and nothing the staff noted on it.
 */
public final class ReporterNotices implements NoticeSource {

    private static final String KIND = "report";
    /** Enough to recognise one's own words. */
    private static final int QUOTED = 60;

    private final ServiceRegistry services;
    private final ReportService reports;
    private final SettingsService settings;
    private final MessageService messages;

    public ReporterNotices(ServiceRegistry services, ReportService reports, SettingsService settings, MessageService messages) {
        this.services = services;
        this.reports = reports;
        this.settings = settings;
        this.messages = messages;
    }

    /** {@code report} was resolved or rejected; before anybody knows whether its reporter is online somewhere. */
    public void closed(Report report) {
        services.get(PlayerNotices.class).ifPresent(notices ->
                notices.happened(KIND, report.id(), report.reporterId(), report.updatedAt()));
    }

    /** The reporter is on this server and was just told what came of the report. */
    public void told(long reportId, UUID reporterId, Instant closedAt) {
        services.get(PlayerNotices.class).ifPresent(notices -> notices.told(KIND, reportId, reporterId, closedAt));
    }

    @Override
    public String kind() {
        return KIND;
    }

    /** The server the reporter is on decides, not the one the report was closed on - as for a reporter who is online. */
    @Override
    public boolean tellsHere() {
        return settings.get(ReportsSettings.NOTIFY_REPORTER);
    }

    @Override
    public CompletableFuture<Map<Long, UnaryOperator<String>>> texts(UUID playerId, Collection<Long> refs) {
        List<CompletableFuture<Optional<Report>>> found = refs.stream().map(reports::find).toList();
        return CompletableFuture.allOf(found.toArray(CompletableFuture[]::new)).thenApply(ignored -> found.stream()
                .map(CompletableFuture::join).flatMap(Optional::stream)
                .filter(report -> !report.status().isOpen())
                .collect(Collectors.toMap(Report::id, this::text)));
    }

    private UnaryOperator<String> text(Report report) {
        String key = report.status() == ReportStatus.RESOLVED ? "reports.notify.later-resolved" : "reports.notify.later-rejected";
        String reason = report.reason().length() <= QUOTED ? report.reason() : report.reason().substring(0, QUOTED).stripTrailing() + "...";
        return ago -> messages.get(MessageKey.of(key), ago, reason);
    }
}
