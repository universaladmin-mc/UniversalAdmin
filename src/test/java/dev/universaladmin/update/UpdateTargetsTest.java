package dev.universaladmin.update;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What a plugin says about its updates, and what UniversalAdmin only recognizes. */
class UpdateTargetsTest {

    private static final String OFFICIAL = "universaladmin-mc/universaladmin-tab";
    private static final UpdateTarget SWITCHED_OFF = new UpdateTarget("UniversalAdminTAB", OFFICIAL, "universaladmin-tab-", "2.0.0",
            Path.of("tab.jar"), false, true);

    private final UpdateTargets targets = new UpdateTargets(() -> List.of(SWITCHED_OFF));

    private static UpdateTarget named(String name, String repository) {
        return new UpdateTarget(name, repository, "tab-", "2.0.0", Path.of("tab.jar"));
    }

    @Test
    void oneThatSaidNothingIsCoveredAnyway() {
        assertEquals(List.of(SWITCHED_OFF), targets.all());
    }

    @Test
    void whatItSaysItselfCounts() {
        UpdateTarget running = named("UniversalAdminTAB", OFFICIAL);
        targets.add(running);
        assertEquals(List.of(running), targets.all(), "once, not twice");

        targets.remove("UniversalAdminTAB");
        assertEquals(List.of(SWITCHED_OFF), targets.all(), "switched off later, it can still be updated");
    }

    /** Somebody's own version of the extension must not be replaced by the official one. */
    @Test
    void oneFromAnotherRepositoryIsNeverTakenForTheOfficialOne() {
        targets.add(named("UniversalAdminTAB", "someone/universaladmin-tab"));
        targets.remove("UniversalAdminTAB");

        assertEquals(List.of(), targets.all());
    }

    @Test
    void anExtensionByOthersIsCoveredWhileItRuns() {
        targets.add(named("Other", "someone/other"));
        targets.remove("Other");

        assertEquals(List.of(SWITCHED_OFF), targets.all());
    }
}
