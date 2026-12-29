package dev.universaladmin.modules.auditlog.gui;

import dev.universaladmin.audit.AuditQuery;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.GuiSession;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * What of the audit log is shown - every part can be combined with the others,
 * {@code null} is "all". Kept in the {@link GuiSession}, so it is still there
 * after looking at an entry.
 *
 * @param who    who did it
 * @param whom   whom it was done to
 * @param module what it was about, a module's key
 */
record AuditLogFilter(PlayerRef who, PlayerRef whom, String module, Period period, boolean failuresOnly) {

    /** The days people ask about: "who did that yesterday?" */
    enum Period {
        ALL, TODAY, YESTERDAY, WEEK;

        /** @param now with the time zone in which a day begins */
        Instant from(ZonedDateTime now) {
            ZonedDateTime today = now.truncatedTo(ChronoUnit.DAYS);
            return switch (this) {
                case ALL -> null;
                case TODAY -> today.toInstant();
                case YESTERDAY -> today.minusDays(1).toInstant();
                case WEEK -> now.minusDays(7).toInstant();
            };
        }

        Instant to(ZonedDateTime now) {
            return this == YESTERDAY ? now.truncatedTo(ChronoUnit.DAYS).toInstant().minusMillis(1) : null;
        }
    }

    static final AuditLogFilter NONE = new AuditLogFilter(null, null, null, Period.ALL, false);

    private static final String ATTRIBUTE = AuditLogListPage.ID + ".filter";
    /** Where each page after the first begins: the id of the last entry of the page before. */
    private static final String PAGES = AuditLogListPage.ID + ".pages";

    static AuditLogFilter of(GuiSession session) {
        return session.attribute(ATTRIBUTE).filter(AuditLogFilter.class::isInstance).map(AuditLogFilter.class::cast).orElse(NONE);
    }

    /** From now on the list shows this, from its beginning: page 3 of the last filter means nothing in another one. */
    void use(GuiSession session) {
        session.setAttribute(ATTRIBUTE, this);
        session.removeAttribute(PAGES);
    }

    @SuppressWarnings("unchecked")
    static List<Long> pages(GuiSession session) {
        return session.attribute(PAGES).filter(List.class::isInstance).map(pages -> (List<Long>) pages).orElse(List.of());
    }

    static void nextPage(GuiSession session, long after) {
        List<Long> pages = new ArrayList<>(pages(session));
        pages.add(after);
        session.setAttribute(PAGES, List.copyOf(pages));
    }

    static void previousPage(GuiSession session) {
        List<Long> pages = pages(session);
        if (!pages.isEmpty()) {
            session.setAttribute(PAGES, pages.subList(0, pages.size() - 1));
        }
    }

    boolean active() {
        return !equals(NONE);
    }

    AuditQuery query(int pageSize, ZonedDateTime now) {
        return AuditQuery.builder()
                .actorId(who == null ? null : who.id())
                .targetId(whom == null ? null : whom.id().toString())
                .module(module)
                .success(failuresOnly ? Boolean.FALSE : null)
                .timeRange(period.from(now), period.to(now))
                .pageSize(pageSize)
                .build();
    }

    AuditLogFilter by(PlayerRef player) {
        return new AuditLogFilter(player, whom, module, period, failuresOnly);
    }

    AuditLogFilter about(PlayerRef player) {
        return new AuditLogFilter(who, player, module, period, failuresOnly);
    }

    AuditLogFilter in(String moduleKey) {
        return new AuditLogFilter(who, whom, moduleKey, period, failuresOnly);
    }

    AuditLogFilter during(Period time) {
        return new AuditLogFilter(who, whom, module, time, failuresOnly);
    }

    AuditLogFilter onlyFailures(boolean only) {
        return new AuditLogFilter(who, whom, module, period, only);
    }
}
