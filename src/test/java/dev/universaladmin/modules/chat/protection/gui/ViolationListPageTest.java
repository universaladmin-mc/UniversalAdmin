package dev.universaladmin.modules.chat.protection.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.modules.chat.protection.ProtectionRule;
import dev.universaladmin.modules.chat.protection.Reaction;
import dev.universaladmin.modules.chat.protection.Surface;
import dev.universaladmin.modules.chat.protection.Violation;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ViolationListPageTest {

    /** Written under a nick that may be gone again, or another one by now. */
    @Test
    void whoMayNotSeeRealNamesReadsTheNameOfThatTime() {
        UUID id = UUID.randomUUID();
        Violation violation = new Violation(1, null, id, "Steve", "Alex", ProtectionRule.CAPS, Surface.CHAT, Reaction.ALLOW, "HI", "100 %", Instant.now());

        Violation inTheList = ViolationListPage.withoutRealName(violation, null);
        assertEquals(List.of("Alex", "Alex"), List.of(inTheList.playerName(), inTheList.shownName()));
        // Opened from the profile of "Kim": that this is Alex, too, is just as much a secret.
        Violation ofOnePlayer = ViolationListPage.withoutRealName(violation, new PlayerRef(id, "Kim"));
        assertEquals(List.of("Kim", "Kim"), List.of(ofOnePlayer.playerName(), ofOnePlayer.shownName()));
        assertEquals(violation.text(), ofOnePlayer.text());
    }
}
