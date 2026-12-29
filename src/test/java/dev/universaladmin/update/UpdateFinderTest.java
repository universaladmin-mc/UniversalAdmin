package dev.universaladmin.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.update.UpdateEntry.Status;
import dev.universaladmin.update.UpdateProblem.Reason;
import java.io.IOException;
import java.net.ConnectException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The list of {@code /admin update}: every plugin, how it stands, and what depends on what. */
class UpdateFinderTest {

    @Test
    void everyPluginIsInTheListUniversalAdminFirst() {
        UpdateBench bench = new UpdateBench("2.6.0").extension("Tab", "2.0.0", "2.0.0").extension("Alpha", "1.0.0", "2.0.0");
        bench.extension("Gone", "1.0.0", "1.0.0").fails("Gone", HttpGitHubReleaseClient.failureFor(404));

        UpdateList list = bench.look();

        assertEquals(List.of("UniversalAdmin", "Alpha", "Gone", "Tab"), list.entries().stream().map(UpdateEntry::name).toList());
        assertEquals(List.of(Status.AVAILABLE, Status.AVAILABLE, Status.UNKNOWN, Status.CURRENT),
                list.entries().stream().map(UpdateEntry::status).toList());
        assertEquals(Reason.NO_RELEASE, entry(list, "Gone").problem().reason());
        assertEquals("2.6.0", entry(list, "UniversalAdmin").newest());
        assertFalse(entry(list, "UniversalAdmin").newMajor());
        assertTrue(entry(list, "Alpha").newMajor());
        assertTrue(bench.downloaded.isEmpty(), "looking downloads nothing");
    }

    @Test
    void aConnectionThatFailsSaysSo() {
        UpdateBench bench = new UpdateBench("2.5.0");
        bench.fails(UpdateBench.CORE, new IOException("connection refused"));

        UpdateProblem problem = entry(bench.look(), "UniversalAdmin").problem();

        assertEquals(new UpdateProblem(Reason.UNREACHABLE, List.of("connection refused")), problem);
        assertEquals(List.of("ConnectException"), UpdateProblem.of(new ConnectException()).details(), "the JDK gives it no message");
    }

    @Test
    void anExtensionThatNeedsTheNewUniversalAdminIsInstalledWithIt() {
        UpdateBench bench = new UpdateBench("2.6.0").extension("Tab", "2.0.0", "2.1.0", "needs-universaladmin-2.6.0.txt");

        UpdateEntry tab = entry(bench.look(), "Tab");

        assertEquals(Status.AVAILABLE, tab.status());
        assertTrue(tab.withCore());
    }

    @Test
    void anExtensionThatNeedsAUniversalAdminThereIsNotCannotBeInstalled() {
        UpdateBench bench = new UpdateBench("2.6.0").extension("Tab", "2.0.0", "2.1.0", "needs-universaladmin-2.7.0.txt");

        UpdateList list = bench.look();

        assertEquals(Status.BLOCKED, entry(list, "Tab").status());
        assertEquals(new UpdateProblem(Reason.NEEDS_UNIVERSALADMIN, List.of("2.7.0")), entry(list, "Tab").problem());
        assertEquals(List.of("UniversalAdmin"), list.installable().stream().map(UpdateEntry::name).toList());
    }

    @Test
    void anExtensionThatIsSwitchedOffIsInTheListAndCanBeUpdated() {
        UpdateBench bench = new UpdateBench("2.5.0").switchedOff("universaladmin-tab", "2.0.0", "2.1.0");

        UpdateEntry tab = entry(bench.look(), "universaladmin-tab");
        bench.confirm("universaladmin-tab");

        assertEquals(Status.AVAILABLE, tab.status());
        assertFalse(tab.target().running());
        assertEquals(List.of("universaladmin-tab 2.1.0"), bench.downloaded);
    }

    @Test
    void theNewUniversalAdminSaysWhichExtensionsItLeavesBehind() {
        UpdateBench bench = new UpdateBench("3.0.0")
                .official("universaladmin-tab", "2.0.0", "3.0.0")
                .official("universaladmin-vault", "2.0.0", "2.0.0")
                .official("universaladmin-discord", "2.0.0", "2.0.0")
                .extension("universaladminish", "1.0.0", "1.0.0")
                .switchedOff("universaladmin-minimotd", "1.0.0", "1.0.0")
                .release(UpdateBench.CORE, "3.0.0", "needs-universaladmin-tab-3.0.0.txt", "needs-universaladmin-vault-2.1.txt",
                        "needs-universaladmin-discord-2.0.0.txt", "needs-universaladminish-9.0.0.txt",
                        "needs-universaladmin-minimotd-2.0.0.txt");

        UpdateList list = bench.look();

        assertEquals(List.of(new StoppedExtension("universaladmin-tab", "2.0.0", "3.0.0"),
                new StoppedExtension("universaladmin-vault", "2.0.0", "2.1")), list.stopped());
        assertTrue(list.offersNewerOf(list.stopped().getFirst()));
        assertFalse(list.offersNewerOf(list.stopped().getLast()));
        assertEquals(Status.AVAILABLE, entry(list, UpdateBench.CORE).status(), "a warning, not a ban");

        bench.confirm("universaladmin-tab");
        assertEquals(List.of("universaladmin-vault"), bench.look().stopped().stream().map(StoppedExtension::name).toList(),
                "the new version already waits for the same restart");
    }

    @Test
    void whatIsNotKnownIsNotSaid() {
        UpdateBench bench = new UpdateBench("3.0.0")
                .official("universaladmin-tab", "2.0.0", "2.0.0")
                .official("universaladmin-vault", "my-own-build", "2.0.0")
                .release(UpdateBench.CORE, "3.0.0", "needs-universaladmin-tab-new.txt", "needs-universaladmin-vault-9.0.0.txt");
        assertEquals(List.of(), bench.look().stopped());

        UpdateBench upToDate = new UpdateBench("2.5.0").official("universaladmin-tab", "2.0.0", "2.0.0")
                .release(UpdateBench.CORE, "2.5.0", "needs-universaladmin-tab-3.0.0.txt");
        assertEquals(List.of(), upToDate.look().stopped(), "this UniversalAdmin runs already");
    }

    /** It was shown as up to date, and the restart installed it. */
    @Test
    void whatWaitsIsShownEvenIfItWasWithdrawn() {
        UpdateBench bench = new UpdateBench("2.7.0");
        bench.look();
        bench.confirm(null);
        assertNull(entry(bench.look(), UpdateBench.CORE).withdrawn());

        bench.release(UpdateBench.CORE, "2.5.0");
        bench.later(Duration.ofMinutes(6));
        UpdateEntry waiting = entry(bench.look(), UpdateBench.CORE);

        assertEquals(Status.WAITING, waiting.status());
        assertEquals("2.7.0", waiting.newest());
        assertEquals("2.7.0", waiting.withdrawn().version());
        assertEquals(Path.of("update", "UniversalAdmin.jar"), waiting.withdrawn().file());

        bench.fails(UpdateBench.CORE, new IOException("timeout"));
        bench.later(Duration.ofMinutes(6));
        assertEquals(Status.WAITING, entry(bench.look(), UpdateBench.CORE).status(), "whatever GitHub answers");
    }

    @Test
    void aWithdrawnVersionCanBeReplacedByTheOneThatIsOffered() {
        UpdateBench bench = new UpdateBench("2.7.0");
        bench.look();
        bench.confirm(null);
        bench.release(UpdateBench.CORE, "2.6.1");
        bench.later(Duration.ofMinutes(6));

        UpdateEntry offered = entry(bench.look(), UpdateBench.CORE);
        assertEquals(Status.AVAILABLE, offered.status());
        assertEquals("2.6.1", offered.newest());
        assertEquals("2.7.0", offered.withdrawn().version());

        bench.confirm(null);
        assertEquals(Map.of(UpdateBench.CORE, "2.6.1"), bench.state.waitingForRestart());
        assertNull(entry(bench.look(), UpdateBench.CORE).withdrawn());
    }

    @Test
    void ofTwoMarkersTheStricterOneCounts() {
        UpdateBench bench = new UpdateBench("2.6.0")
                .extension("Tab", "2.0.0", "2.1.0", "needs-universaladmin-2.5.0.txt", "needs-universaladmin-2.10.0.txt")
                .extension("Odd", "2.0.0", "2.1.0", "needs-universaladmin-2.5.0.txt", "needs-universaladmin-new.txt");

        UpdateList list = bench.look();

        assertEquals(UpdateProblem.of(Reason.NEEDS_UNIVERSALADMIN, "2.10.0"), entry(list, "Tab").problem());
        assertEquals(Status.BLOCKED, entry(list, "Odd").status());
    }

    /** Nobody knows then whether the UniversalAdmin it needs can be had. */
    @Test
    void itCannotBeInstalledEitherWhileUniversalAdminCannotBeChecked() {
        UpdateBench bench = new UpdateBench("2.6.0").extension("Tab", "2.0.0", "2.1.0", "needs-universaladmin-2.6.0.txt");
        bench.fails(UpdateBench.CORE, new IOException("timeout"));

        assertEquals(Status.BLOCKED, entry(bench.look(), "Tab").status());
    }

    @Test
    void whatTheRunningUniversalAdminIsEnoughForNeedsNothingElse() {
        UpdateBench bench = new UpdateBench("2.6.0")
                .extension("Same", "2.0.0", "2.1.0", "needs-universaladmin-2.5.0.txt")
                .extension("Short", "2.0.0", "2.1.0", "needs-universaladmin-2.5.txt")
                .extension("Silent", "2.0.0", "2.1.0")
                .extension("Odd", "2.0.0", "2.1.0", "needs-universaladmin-new.txt");

        UpdateList list = bench.look();

        for (String name : List.of("Same", "Short", "Silent")) {
            assertEquals(Status.AVAILABLE, entry(list, name).status(), name);
            assertFalse(entry(list, name).withCore(), name);
        }
        assertEquals(Status.BLOCKED, entry(list, "Odd").status(), "what cannot be read is not installed");
    }

    @Test
    void lookingAgainAsksGitHubOnlyAfterFiveMinutes() {
        UpdateBench bench = new UpdateBench("2.6.0").extension("Tab", "2.0.0", "2.0.0");
        bench.fails("Tab", new IOException("timeout"));

        bench.look();
        bench.later(Duration.ofMinutes(4));
        bench.look();

        assertEquals(1, bench.asked.stream().filter(UpdateTargets.CORE_REPOSITORY::equals).count());
        assertEquals(2, bench.asked.stream().filter("someone/Tab"::equals).count(), "nothing to remember of a failure");

        bench.later(Duration.ofMinutes(2));
        bench.look();
        assertEquals(2, bench.asked.stream().filter(UpdateTargets.CORE_REPOSITORY::equals).count());
    }

    @Test
    void onlyAPageOnGitHubBecomesALink() {
        assertEquals(Optional.of("https://github.com/a/b/releases/tag/v1.0.0"), notes("https://github.com/a/b/releases/tag/v1.0.0"));
        assertEquals(Optional.empty(), notes("https://example.com/v1.0.0"));
        assertEquals(Optional.empty(), notes("https://github.com/a/b/releases/tag/v1'><red>"));
    }

    private static Optional<String> notes(String page) {
        return new UpdateEntry(new UpdateBench("2.5.0").targets.all().getFirst(), Status.AVAILABLE,
                new GitHubRelease("v3.0.0", page, false, List.of()), false, null, null).releaseNotes();
    }

    private static UpdateEntry entry(UpdateList list, String name) {
        return list.find(name).orElseThrow();
    }
}
