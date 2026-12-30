package dev.universaladmin.modules.reports;

import static dev.universaladmin.core.NickedPlayer.NICK;
import static dev.universaladmin.core.NickedPlayer.REAL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.universaladmin.core.NickedPlayer;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReportNamesTest {

    @Test
    void aReportNamesThePlayerAsTheReaderMayKnowThem() {
        try (NickedPlayer server = new NickedPlayer()) {
            Report report = Report.open(UUID.randomUUID(), "Steve", server.id, REAL, "sings", null, null, null, null, null, Instant.now());

            assertEquals(NICK, ReportNames.target(report, server.aide));
            assertEquals(REAL, ReportNames.target(report, server.lead));
            assertEquals(REAL, ReportNames.asKnown(report, server.aide, server.byRealName()).targetName(), "their reports, as asked for");

            Report theirs = Report.open(server.id, REAL, UUID.randomUUID(), "Steve", "sings", null, null, null, null, null, Instant.now());
            assertEquals(NICK, ReportNames.reporter(theirs, server.aide));
            assertEquals(REAL, ReportNames.reporter(theirs, server.lead));

            Report given = report.claim(server.id, REAL, Instant.now());
            assertEquals(NICK, ReportNames.asKnown(given, server.aide, null).handlerName(), "it was given to them by the nick");
            assertEquals(REAL, ReportNames.asKnown(given, server.lead, null).handlerName());
            assertNull(ReportNames.asKnown(report, server.aide, null).handlerName());

            server.left();
            assertEquals(NICK, ReportNames.target(report, server.aide));
        }
    }
}
