package dev.universaladmin.modules.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class ModerationFormatTest {

    /** /tempban Steve permanent is refused - so it must not be offered. */
    @Test
    void aTemporaryPunishmentIsNotOfferedForever() {
        assertEquals(List.of("10m", "30d", "a week"),
                ModerationFormat.temporary(List.of("10m", "30d", "permanent", "Perm", "a week")));
    }
}
