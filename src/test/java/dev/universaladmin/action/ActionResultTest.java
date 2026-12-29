package dev.universaladmin.action;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.SQLException;
import org.junit.jupiter.api.Test;

class ActionResultTest {

    private static String message(Throwable error) {
        return ((ActionResult.Failure<Object>) ActionResult.internalError(error)).message();
    }

    /** "Failed to save punishment 0" alone did not tell the owner that the disk was full. */
    @Test
    void anInternalErrorNamesItsInnermostCause() {
        SQLException full = new SQLException("[SQLITE_FULL] database or disk is full");

        assertEquals("Failed to save punishment 0 - java.sql.SQLException: [SQLITE_FULL] database or disk is full",
                message(new IllegalStateException("Failed to save punishment 0", new RuntimeException("wrapped", full))));
    }

    @Test
    void nothingIsSaidTwice() {
        assertEquals("no more ink", message(new IllegalStateException("no more ink")));
        assertEquals("java.lang.IllegalStateException: no more ink", message(new RuntimeException(new IllegalStateException("no more ink"))));
    }
}
