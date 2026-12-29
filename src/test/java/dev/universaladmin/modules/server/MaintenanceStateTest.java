package dev.universaladmin.modules.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.modules.server.action.AllowedPlayersInput;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MaintenanceStateTest {

    /** Two had the list open: whoever saved last dropped the name the other one had just added. */
    @Test
    void editingTheListKeepsWhatSomebodyElseChangedMeanwhile() {
        MaintenanceState now = allowing("alex", "ben", "added");

        assertEquals(Set.of("alex", "ben", "added", "carl"), now.allowedAfterEdit(Set.of("alex", "ben"), typed("Alex, ben, Carl")));
        assertEquals(Set.of("ben", "added"), now.allowedAfterEdit(Set.of("alex", "ben"), typed("ben")));
        assertEquals(Set.of("alex"), allowing("alex").allowedAfterEdit(Set.of("alex", "takenoff"), typed("alex, takenoff")));
    }

    @Test
    void anEmptyFieldTakesEverybodyOffWhoWasInIt() {
        assertEquals(Set.of(), allowing("alex", "ben").allowedAfterEdit(Set.of("alex", "ben"), typed(" ")));
        assertEquals(Set.of(), allowing("alex").allowedAfterEdit(Set.of("alex"), typed(null)));
    }

    /** With the reason it is on for, or somebody would switch off what a colleague has just begun. */
    @Test
    void whoSawItOffDoesNotKnowThatItIsOn() {
        MaintenanceState off = new MaintenanceState(false, "last time", null, Set.of(), Instant.EPOCH, "Nora");
        MaintenanceState on = new MaintenanceState(true, "update", null, Set.of(), Instant.EPOCH, "Nora");
        MaintenanceState another = new MaintenanceState(true, "new world", null, Set.of(), Instant.EPOCH, "Ben");

        assertFalse(on.isStillAsIn(off));
        assertFalse(another.isStillAsIn(on));
        assertTrue(on.isStillAsIn(new MaintenanceState(true, "update", null, Set.of("alex"), Instant.now(), "Ben")), "only the list differs");
        assertTrue(off.isStillAsIn(MaintenanceState.disabled()));
    }

    private static Set<String> typed(String names) {
        return AllowedPlayersInput.typed(Set.of(), names).wanted();
    }

    private static MaintenanceState allowing(String... names) {
        return new MaintenanceState(true, null, null, Set.of(names), Instant.EPOCH, "Nora");
    }
}
