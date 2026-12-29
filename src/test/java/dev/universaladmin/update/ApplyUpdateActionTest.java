package dev.universaladmin.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.permission.PermissionEvaluator;
import dev.universaladmin.update.UpdateEntry.Status;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Test;

/** {@code /admin update confirm} installs what was shown, or nothing. */
class ApplyUpdateActionTest {

    @Test
    void installsEverythingThatWasShownANewMajorVersionToo() {
        UpdateBench bench = new UpdateBench("3.0.0").extension("Discord", "2.0.0", "2.0.0").extension("Tab", "2.0.0", "2.1.0");
        bench.look();

        List<UpdateApplyResult> results = success(bench.confirm(null));

        assertEquals(List.of(new UpdateApplyResult("UniversalAdmin", "3.0.0", null), new UpdateApplyResult("Tab", "2.1.0", null)), results);
        assertEquals(List.of("UniversalAdmin 3.0.0", "Tab 2.1.0"), bench.downloaded);
        assertEquals(Map.of("UniversalAdmin", "3.0.0", "Tab", "2.1.0"), bench.state.waitingForRestart());
        assertEquals(Status.WAITING, bench.look().find("Tab").orElseThrow().status());
    }

    @Test
    void installsOnlyThePluginThatWasNamed() {
        UpdateBench bench = new UpdateBench("2.6.0").extension("Tab", "2.0.0", "2.1.0");
        bench.look();

        success(bench.confirm("tab"));

        assertEquals(List.of("Tab 2.1.0"), bench.downloaded);
        // The same list still offers the other one.
        success(bench.confirm("UniversalAdmin"));
        assertEquals(List.of("Tab 2.1.0", "UniversalAdmin 2.6.0"), bench.downloaded);
    }

    @Test
    void whoHasNotLookedInstallsNothing() {
        UpdateBench bench = new UpdateBench("2.6.0");
        Actor other = Actor.player(UUID.randomUUID(), "Other", PermissionEvaluator.allowAll());
        bench.look(other);

        assertEquals(FailureReason.CONFLICT, failure(bench.confirm(null)));
        success(bench.confirm(other, null));
    }

    @Test
    void aListOlderThanTenMinutesInstallsNothing() {
        UpdateBench bench = new UpdateBench("2.6.0");
        bench.look();
        bench.later(Duration.ofMinutes(11));

        assertEquals(FailureReason.CONFLICT, failure(bench.confirm(null)));
        assertTrue(bench.downloaded.isEmpty());

        bench.look();
        bench.later(Duration.ofMinutes(9));
        success(bench.confirm(null));
    }

    @Test
    void anotherReleaseByNowInstallsNothingAndIsInTheNextList() {
        UpdateBench bench = new UpdateBench("2.6.0").extension("Tab", "2.0.0", "2.1.0");
        bench.look();
        bench.release("Tab", "2.1.1");

        assertEquals(FailureReason.CONFLICT, failure(bench.confirm(null)));

        assertTrue(bench.downloaded.isEmpty(), "not even the one that has not changed");
        assertEquals("2.1.1", bench.look().find("Tab").orElseThrow().newest());
        success(bench.confirm(null));
        assertEquals(List.of("UniversalAdmin 2.6.0", "Tab 2.1.1"), bench.downloaded);
    }

    @Test
    void namesThatOfferNothingAreAnswered() {
        UpdateBench bench = new UpdateBench("2.5.0").extension("Tab", "2.0.0", "2.1.0", "needs-universaladmin-9.0.0.txt");
        bench.look();

        for (String plugin : new String[] {null, "UniversalAdmin", "Tab", "Vault"}) {
            assertEquals(FailureReason.NOT_FOUND, failure(bench.confirm(plugin)), String.valueOf(plugin));
        }
        assertTrue(bench.downloaded.isEmpty());
    }

    @Test
    void confirmingTwiceDownloadsOnce() {
        UpdateBench bench = new UpdateBench("2.6.0");
        bench.look();

        success(bench.confirm(null));

        assertEquals(FailureReason.NOT_FOUND, failure(bench.confirm(null)));
        assertEquals(List.of("UniversalAdmin 2.6.0"), bench.downloaded);
    }

    @Test
    void whatNeedsTheNewUniversalAdminBringsItAlong() {
        UpdateBench bench = new UpdateBench("2.6.0").extension("Tab", "2.0.0", "2.1.0", "needs-universaladmin-2.6.0.txt")
                .extension("Discord", "2.0.0", "2.2.0");
        bench.look();

        success(bench.confirm("Tab"));

        assertEquals(List.of("UniversalAdmin 2.6.0", "Tab 2.1.0"), bench.downloaded);
    }

    /** Otherwise the server would start with an extension that switches itself off. */
    @Test
    void withoutTheNewUniversalAdminWhatNeedsItIsNotInstalledEither() {
        UpdateBench bench = new UpdateBench("2.6.0").extension("Tab", "2.0.0", "2.1.0", "needs-universaladmin-2.6.0.txt")
                .extension("Discord", "2.0.0", "2.2.0");
        bench.brokenDownloads.add(UpdateBench.CORE);
        bench.look();

        List<UpdateApplyResult> results = success(bench.confirm(null));

        assertEquals(List.of("Discord 2.2.0"), bench.downloaded);
        assertEquals(List.of("UniversalAdmin", "Discord", "Tab"), results.stream().map(UpdateApplyResult::name).toList());
        assertEquals(UpdateProblem.Reason.WRONG_CHECKSUM, results.get(0).problem().reason());
        assertEquals(UpdateProblem.of(UpdateProblem.Reason.NEEDS_UNIVERSALADMIN, "2.6.0"), results.get(2).problem());
        assertEquals(Map.of("Discord", "2.2.0"), bench.state.waitingForRestart());
    }

    @Test
    void aPluginThatCannotBeAskedAgainDoesNotHoldBackTheOthers() {
        UpdateBench bench = new UpdateBench("2.6.0").extension("Tab", "2.0.0", "2.1.0");
        bench.look();
        bench.fails("Tab", HttpGitHubReleaseClient.failureFor(403));

        List<UpdateApplyResult> results = success(bench.confirm(null));

        assertEquals(List.of("UniversalAdmin 2.6.0"), bench.downloaded);
        assertEquals(1, results.stream().filter(result -> !result.applied()).count());
    }

    /** An extension's repository name with a space made the request's address invalid - and UniversalAdmin's update fail. */
    @Test
    void aPluginWithABrokenRepositoryNameDoesNotHoldBackTheOthers() {
        UpdateBench bench = new UpdateBench("2.6.0").extension("Bro ken", "2.0.0", "2.1.0");
        UpdateFinder finder = new UpdateFinder(bench.scheduler, bench.targets,
                repository -> repository.contains(" ") ? new HttpGitHubReleaseClient(repository, "2.5.0")
                        : () -> new GitHubRelease("v2.6.0", "", false, List.of()),
                bench.state, bench.clock, UpdateBench.LOGGER);

        UpdateList list = finder.look().join();

        assertEquals(List.of(Status.AVAILABLE, Status.UNKNOWN), list.entries().stream().map(UpdateEntry::status).toList());
    }

    @Test
    void theAuditLogNamesWhatWasInstalled() {
        UpdateApplyResult installed = new UpdateApplyResult("UniversalAdmin", "2.6.0", null);
        UpdateApplyResult failed = new UpdateApplyResult("Tab", "2.1.0", UpdateProblem.of(UpdateProblem.Reason.NO_JAR, "x"));

        AuditDetails both = ApplyUpdateAction.auditDetails(ActionResult.success(List.of(installed, failed)), problem -> "no jar");
        assertEquals("UniversalAdmin 2.6.0", both.newValue());
        assertEquals("Tab 2.1.0: no jar", both.reason());

        AuditDetails none = ApplyUpdateAction.auditDetails(ActionResult.success(List.of(failed)), problem -> "no jar");
        assertNull(none.newValue());
        assertEquals("Tab 2.1.0: no jar", none.reason(), "it used to look like an update that worked");
    }

    /** The version was all that was compared. */
    @Test
    void anotherFileUnderTheSameVersionInstallsNothing() {
        UpdateBench bench = new UpdateBench("2.6.0");
        bench.uploadsAgain(UpdateBench.CORE, "2.6.0");
        bench.look();
        bench.uploadsAgain(UpdateBench.CORE, "2.6.0");

        assertEquals(FailureReason.CONFLICT, failure(bench.confirm(null)));
        assertTrue(bench.downloaded.isEmpty());

        bench.look();
        success(bench.confirm(null));
        assertEquals(List.of("UniversalAdmin 2.6.0"), bench.downloaded);
    }

    /** They used to wait, behind a stalled download until the restart. */
    @Test
    void whoConfirmsWhileADownloadIsRunningIsToldAtOnce() throws Exception {
        UpdateBench bench = new UpdateBench("2.6.0");
        bench.look();
        CountDownLatch running = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(1);
        Thread somebodyElse = Thread.ofVirtual().start(() -> {
            bench.installer.begin();
            running.countDown();
            try {
                finished.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            bench.installer.finish();
        });
        running.await();

        assertEquals(FailureReason.VALIDATION, failure(bench.confirm(null)));
        assertTrue(bench.downloaded.isEmpty());

        finished.countDown();
        somebodyElse.join();
        success(bench.confirm(null));
    }

    /** 2.7.0 waits together with an extension that needs it, and disappears from GitHub. */
    @Test
    void theUniversalAdminAnExtensionNeedsIsNotReplacedByAnOlderOne() {
        UpdateBench bench = new UpdateBench("2.7.0").extension("Tab", "2.0.0", "2.1.0", "needs-universaladmin-2.7.0.txt");
        bench.look();
        success(bench.confirm(null));
        bench.release(UpdateBench.CORE, "2.6.1");
        bench.later(UpdateFinder.REMEMBERED.plusSeconds(1));

        assertEquals(Status.WAITING, bench.look().find(UpdateBench.CORE).orElseThrow().status());
        assertEquals(FailureReason.NOT_FOUND, failure(bench.confirm(null)));
        assertEquals(List.of("UniversalAdmin 2.7.0", "Tab 2.1.0"), bench.downloaded);
    }

    /** The list and the log tell the owner to delete the file of a version that was withdrawn. */
    @Test
    void anUpdateWhoseFileWasDeletedDoesNotWaitAnyMore() throws IOException {
        UpdateBench bench = new UpdateBench("2.6.0").extension("Tab", "2.0.0", "2.1.0", "needs-universaladmin-2.6.0.txt");
        bench.look();
        success(bench.confirm(UpdateBench.CORE));
        assertEquals(Status.WAITING, bench.look().find(UpdateBench.CORE).orElseThrow().status());

        Files.delete(bench.waiting("UniversalAdmin.jar"));

        UpdateList list = bench.look();
        assertEquals(Map.of(), bench.state.waitingForRestart());
        assertEquals(Status.AVAILABLE, list.find(UpdateBench.CORE).orElseThrow().status());
        assertTrue(list.find("Tab").orElseThrow().withCore(), "without the new UniversalAdmin it would not start");
        success(bench.confirm("Tab"));
        assertEquals(List.of("UniversalAdmin 2.6.0", "UniversalAdmin 2.6.0", "Tab 2.1.0"), bench.downloaded);
    }

    /** The same, but the extension was installed by somebody else after the list was made. */
    @Test
    void norIfTheExtensionWasDownloadedMeanwhile() {
        UpdateBench bench = new UpdateBench("2.7.0").extension("Tab", "2.0.0", "2.1.0", "needs-universaladmin-2.7.0.txt");
        Actor other = Actor.player(UUID.randomUUID(), "Other", PermissionEvaluator.allowAll());
        bench.look();
        success(bench.confirm(UpdateBench.CORE));
        bench.release(UpdateBench.CORE, "2.6.1");
        bench.later(UpdateFinder.REMEMBERED.plusSeconds(1));
        assertEquals(Status.AVAILABLE, bench.look().find(UpdateBench.CORE).orElseThrow().status());
        bench.look(other);
        success(bench.confirm(other, "Tab"));

        List<UpdateApplyResult> results = success(bench.confirm(UpdateBench.CORE));

        assertEquals(UpdateProblem.of(UpdateProblem.Reason.NEEDED_NEWER, "Tab"), results.getFirst().problem());
        assertEquals(List.of("UniversalAdmin 2.7.0", "Tab 2.1.0"), bench.downloaded);
    }

    private static List<UpdateApplyResult> success(ActionResult<List<UpdateApplyResult>> result) {
        return assertInstanceOf(ActionResult.Success.class, result, result::toString) instanceof ActionResult.Success<?> success
                ? ((List<?>) success.value()).stream().map(UpdateApplyResult.class::cast).toList() : List.of();
    }

    private static FailureReason failure(ActionResult<List<UpdateApplyResult>> result) {
        return assertInstanceOf(ActionResult.Failure.class, result, result::toString).reason();
    }
}
