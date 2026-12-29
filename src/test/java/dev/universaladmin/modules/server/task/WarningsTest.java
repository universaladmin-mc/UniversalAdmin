package dev.universaladmin.modules.server.task;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WarningsTest {

    @Test
    void areReadTheWayPeopleTypeThem() {
        assertEquals(Optional.of(List.of(900, 300, 60, 10)), Warnings.parse("15m, 5m, 1m, 10s"));
        assertEquals(Optional.of(List.of(900, 60)), Warnings.parse("15 min 1 Minute"));
        assertEquals(Optional.of(List.of(3600, 30)), Warnings.parse("1 Std, 30 Sek"));
        assertEquals(Optional.of(List.of(300, 60)), Warnings.parse("5m und 1m"));
        assertEquals(Optional.of(List.of()), Warnings.parse("  "));
    }

    @Test
    void theLongestComesFirstAndNoneTwice() {
        assertEquals(Optional.of(List.of(900, 60, 10)), Warnings.parse("10s, 15m, 60s, 1m"));
    }

    /** Minutes or seconds? Better ask than guess. */
    @ParameterizedTest
    @ValueSource(strings = {"15, 5, 1", "15m, 5", "1 5m", "7h", "0s", "5 months", "x15m", "soon",
            "1s 2s 3s 4s 5s 6s 7s 8s 9s 10s 11s 12s 13s 14s 15s 16s 17s 18s 19s 20s 21s"})
    void whatIsUnclearIsRefused(String typed) {
        assertEquals(Optional.empty(), Warnings.parse(typed));
    }
}
