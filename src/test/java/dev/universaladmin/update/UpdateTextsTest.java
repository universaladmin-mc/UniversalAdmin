package dev.universaladmin.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.Actor;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

/** The list as staff read it, in the real language files. */
class UpdateTextsTest {

    private static final MessageService ENGLISH = RealMessages.load("en_US");

    private final RestartOptions restart = mock(RestartOptions.class);
    private final UpdateTexts texts = new UpdateTexts(restart);

    private static UpdateBench bench() {
        UpdateBench bench = new UpdateBench("2.6.0")
                .extension("Both", "2.0.0", "2.1.0", "needs-universaladmin-2.6.0.txt")
                .extension("Current", "2.0.0", "2.0.0")
                .extension("Future", "2.0.0", "2.1.0", "needs-universaladmin-2.7.0.txt")
                .extension("Gone", "1.0.0", "1.0.0")
                .extension("Major", "2.0.0", "3.0.0");
        bench.fails("Gone", HttpGitHubReleaseClient.failureFor(404));
        return bench;
    }

    @Test
    void theConsoleReadsTheCommands() {
        assertEquals(List.of(
                "Updates",
                "● UniversalAdmin 2.5.0 → 2.6.0",
                "    What is new: https://github.com/universaladmin-mc/UniversalAdmin/releases/tag/v2.6.0",
                "    Only this one: /admin update confirm UniversalAdmin",
                "● Both 2.0.0 → 2.1.0 - needs UniversalAdmin 2.6.0, which is installed with it",
                "    What is new: https://github.com/someone/Both/releases/tag/v2.1.0",
                "    Only this one and UniversalAdmin 2.6.0: /admin update confirm Both",
                "● Current 2.0.0 - up to date",
                "● Future 2.0.0 → 2.1.0 - cannot be installed: it needs UniversalAdmin 2.7.0 or newer, and that is not there",
                "    What is new: https://github.com/someone/Future/releases/tag/v2.1.0",
                "● Gone 1.0.0 - could not be checked: there is no release yet",
                "● Major 2.0.0 → 3.0.0 NEW MAJOR VERSION (read what is new first)",
                "    What is new: https://github.com/someone/Major/releases/tag/v3.0.0",
                "    Only this one: /admin update confirm Major",
                "Install all: /admin update confirm"), plain(texts.list(ENGLISH, bench().look(), false)));
    }

    @Test
    void whatIsSwitchedOffAndWhatTheNewUniversalAdminStopsIsSaid() {
        UpdateBench bench = new UpdateBench("3.0.0")
                .official("universaladmin-tab", "2.0.0", "3.1.0")
                .official("universaladmin-vault", "2.0.0", "2.0.0")
                .switchedOff("universaladmin-discord", "2.0.0", "2.0.0")
                .release(UpdateBench.CORE, "3.0.0", "needs-universaladmin-tab-3.0.0.txt", "needs-universaladmin-vault-2.1.0.txt");

        List<String> lines = plain(texts.list(ENGLISH, bench.look(), true));

        assertEquals(List.of("    universaladmin-tab 2.0.0 will not run with it: install both",
                "    universaladmin-vault 2.0.0 will not run with it, only 2.1.0 or newer",
                "● universaladmin-discord 2.0.0 - up to date - switched off, the server log says why"), lines.subList(2, 5));
        assertEquals(lines.subList(2, 4), plain(texts.list(ENGLISH, bench.look(), false)).subList(2, 4), "above the commands");
    }

    /** Whoever installs only the extension would not have known. */
    @Test
    void aNewMajorUniversalAdminThatComesAlongIsMarkedThereToo() {
        UpdateBench bench = new UpdateBench("3.0.0").extension("Tab", "2.0.0", "2.1.0", "needs-universaladmin-3.0.0.txt");

        String line = texts.list(ENGLISH, bench.look(), true).get(2);

        assertEquals("● Tab 2.0.0 → 2.1.0 - needs UniversalAdmin 3.0.0, which is installed with it NEW MAJOR VERSION (read what is new first)"
                + " [What is new] [Only these two]", plain(List.of(line)).getFirst());
        assertTrue(line.contains("Downloads this one and UniversalAdmin 3.0.0 now"), line);
    }

    @Test
    void aWithdrawnVersionSaysWhatCanBeDone() {
        UpdateBench bench = new UpdateBench("2.7.0");
        bench.look();
        bench.confirm(null);
        bench.release(UpdateBench.CORE, "2.5.0");
        bench.later(UpdateFinder.REMEMBERED.plusSeconds(1));
        assertEquals("● UniversalAdmin 2.5.0 → 2.7.0 - downloaded, in use after the next restart - probably withdrawn: the newest version "
                + "on GitHub is an older one now. Delete " + bench.waiting("UniversalAdmin.jar") + " before the restart if you do not want it",
                plain(texts.list(ENGLISH, bench.look(), false)).get(1));

        bench.release(UpdateBench.CORE, "2.6.1");
        bench.later(UpdateFinder.REMEMBERED.plusSeconds(1));
        assertEquals("● UniversalAdmin 2.5.0 → 2.6.1 - replaces 2.7.0, which waits for the restart but was probably withdrawn",
                plain(texts.list(ENGLISH, bench.look(), false)).get(1));
    }

    @Test
    void aPlayerGetsButtons() {
        List<String> lines = texts.list(ENGLISH, bench().look(), true);

        assertEquals("● Major 2.0.0 → 3.0.0 NEW MAJOR VERSION (read what is new first) [What is new] [Only this one]", plain(lines).get(6));
        assertEquals("[Install all]", plain(lines).getLast());
        assertTrue(lines.get(6).contains("<click:run_command:'/admin update confirm Major'>"), lines.get(6));
        assertTrue(lines.get(6).contains("<click:open_url:'https://github.com/someone/Major/releases/tag/v3.0.0'>"), lines.get(6));
    }

    @Test
    void whenThereIsNothingToInstallNothingIsOffered() {
        List<String> lines = plain(texts.list(ENGLISH, new UpdateBench("2.5.0").look(), true));

        assertEquals(List.of("Updates", "● UniversalAdmin 2.5.0 - up to date"), lines);
    }

    @Test
    void whatIsInstalledSaysHowToGoOn() {
        Actor actor = Actor.console();
        UpdateApplyResult done = new UpdateApplyResult("Tab", "2.1.0", null);
        UpdateApplyResult failed = new UpdateApplyResult("Vault", "2.1.0", UpdateProblem.of(UpdateProblem.Reason.NEEDS_JAVA, "25"));

        assertEquals(List.of("● Tab 2.1.0 is downloaded.", "● Vault 2.1.0 could not be installed: it needs Java 25 or newer",
                "Takes effect with the next restart."), plain(texts.results(ENGLISH, List.of(done, failed), actor, true)));
        assertEquals(1, texts.results(ENGLISH, List.of(failed), actor, true).size(), "nothing a restart would change");

        when(restart.mayRestart(any())).thenReturn(true);
        when(restart.mayPlan(any())).thenReturn(true);
        assertEquals("Takes effect with the next restart. [Restart] [Plan a restart]",
                plain(texts.results(ENGLISH, List.of(done), actor, true)).getLast());
        assertEquals("Takes effect with the next restart. (/admin server restart)",
                plain(texts.results(ENGLISH, List.of(done), actor, false)).getLast());
    }

    @Test
    void everyReasonHasATextInBothLanguages() {
        for (String language : List.of("en_US", "de_DE")) {
            MessageService messages = RealMessages.load(language);
            for (UpdateProblem.Reason reason : UpdateProblem.Reason.values()) {
                String text = UpdateProblem.of(reason, "detail").text(messages);
                assertFalse(text.contains("missing") && text.startsWith("[") || text.isBlank(), text);
            }
        }
    }

    /** "no connection to GitHub (ConnectException)" helps nobody who reads it. The log has it. */
    @Test
    void noReasonShowsTheNameOfAnException() {
        List<Exception> errors = List.of(new ConnectException(), new UnknownHostException("api.github.com"), new IllegalStateException("x"),
                new NullPointerException());
        for (String language : List.of("en_US", "de_DE")) {
            MessageService messages = RealMessages.load(language);
            for (Exception error : errors) {
                String text = UpdateProblem.of(error).text(messages);
                assertFalse(text.contains("Exception") || text.contains("{") || text.isBlank() || text.equals("x"), text);
            }
        }
    }

    private static List<String> plain(List<String> lines) {
        return lines.stream().<Component>map(ComponentMessages::render).map(PlainTextComponentSerializer.plainText()::serialize).toList();
    }
}
