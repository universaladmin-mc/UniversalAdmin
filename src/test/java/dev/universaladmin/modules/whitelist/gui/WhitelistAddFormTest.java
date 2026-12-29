package dev.universaladmin.modules.whitelist.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.universaladmin.core.time.DurationParseException;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class WhitelistAddFormTest {

    private final Instant now = Instant.parse("2026-12-24T18:00:00Z");

    @Test
    void theChosenOrTypedDurationIsCountedFromNow() {
        assertNull(WhitelistAddForm.expiry("permanent", now));
        assertEquals(Instant.parse("2026-12-31T18:00:00Z"), WhitelistAddForm.expiry("7d", now));
        assertEquals(Instant.parse("2026-12-25T06:00:00Z"), WhitelistAddForm.expiry("12h", now));
    }

    @Test
    void aTypoIsNotTakenForNoEnd() {
        assertThrows(DurationParseException.class, () -> WhitelistAddForm.expiry("a week", now));
    }
}
