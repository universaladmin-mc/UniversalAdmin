package dev.universaladmin.modules.reports;

import static dev.universaladmin.core.NickedPlayer.NICK;
import static dev.universaladmin.core.NickedPlayer.REAL;
import static org.junit.jupiter.api.Assertions.assertEquals;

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
            assertEquals(REAL, ReportNames.target(report, server.aide, server.byRealName()), "their reports, as asked for");

            Report theirs = Report.open(server.id, REAL, UUID.randomUUID(), "Steve", "sings", null, null, null, null, null, Instant.now());
            assertEquals(NICK, ReportNames.reporter(theirs, server.aide));
            assertEquals(REAL, ReportNames.reporter(theirs, server.lead));

            server.left();
            assertEquals(NICK, ReportNames.target(report, server.aide));
        }
    }
}
