package dev.universaladmin.modules.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MaintenanceStateTest {

    /** Two had the list open: whoever saved last dropped the name the other one had just added. */
    @Test
    void editingTheListKeepsWhatSomebodyElseChangedMeanwhile() {
        MaintenanceState now = allowing("alex", "ben", "added");

        assertEquals(Set.of("alex", "ben", "added", "carl"), now.allowedAfterEdit(Set.of("alex", "ben"), "Alex, ben, Carl"));
        assertEquals(Set.of("ben", "added"), now.allowedAfterEdit(Set.of("alex", "ben"), "ben"));
        assertEquals(Set.of("alex"), allowing("alex").allowedAfterEdit(Set.of("alex", "takenoff"), "alex, takenoff"));
    }

    @Test
    void anEmptyFieldTakesEverybodyOffWhoWasInIt() {
        assertEquals(Set.of(), allowing("alex", "ben").allowedAfterEdit(Set.of("alex", "ben"), " "));
        assertEquals(Set.of(), allowing("alex").allowedAfterEdit(Set.of("alex"), null));
    }

    private static MaintenanceState allowing(String... names) {
        return new MaintenanceState(true, null, null, Set.of(names), Instant.EPOCH, "Nora");
    }
}
