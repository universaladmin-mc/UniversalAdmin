package dev.universaladmin.modules.ranks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.Actor;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.ranks.command.RanksCommand;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** What {@code /admin ranks} says besides who has which rank: whatever the owner would otherwise not notice. The page shows the same lines. */
class RanksCommandTest {

    @ParameterizedTest
    @ValueSource(strings = {"en_US", "de_DE"})
    void theListSaysHowToProtectThem(String language) {
        String shown = shown(language, false);

        assertTrue(shown.contains(line(language, "ranks.operators.unprotected")), shown);
        assertTrue(shown.contains("ranks.protect-operators: true"), shown);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en_US", "de_DE"})
    void theListSaysThatTheyAreProtected(String language) {
        String shown = shown(language, true);

        assertTrue(shown.contains(line(language, "ranks.operators.protected")), shown);
        assertEquals(-1, shown.indexOf("protect-operators"), shown);
    }

    /** An admin who does not find the schedule has to learn why somewhere. */
    @ParameterizedTest
    @ValueSource(strings = {"en_US", "de_DE"})
    void theListSaysWhenTheRanksLackSomething(String language) {
        assertFalse(shown(language, true).contains("ranks.rights-version"));

        rightsVersion = "2.3";

        String shown = shown(language, true);
        assertTrue(shown.contains("ersion 2.3") && shown.contains("ranks.rights-version: \"" + RankRights.NEWEST + "\""), shown);
    }

    /** What an extension brings is told where it is installed, and only what the ranks have on this server. */
    @ParameterizedTest
    @ValueSource(strings = {"en_US", "de_DE"})
    void whatTheRanksMayDoInExtensionsIsShownWhereTheyAre(String language) {
        assertFalse(shown(language, true).contains(line(language, "ranks.extensions.header")));

        installed.add("universaladmin.coreprotect.");
        String shown = shown(language, true);
        assertTrue(shown.contains(line(language, "ranks.extensions.header")), shown);
        assertTrue(shown.contains(line(language, "ranks.standing.helper") + " - " + line(language, "team.extensions.coreprotect.helper")), shown);
        assertTrue(shown.contains(line(language, "ranks.standing.owner") + " - " + line(language, "team.extensions.coreprotect.owner")), shown);
        assertFalse(shown.contains("Vault") || shown.contains("WorldGuard"), shown);

        rightsVersion = "2.5";
        shown = shown(language, true);
        assertFalse(shown.contains(line(language, "ranks.extensions.header")), shown);
        assertTrue(shown.contains("ranks.rights-version: \"2.6\""), shown);
    }

    /** Raising the version would change nothing there. */
    @Test
    void nothingIsMissingFromExtensionsThatAreNotThere() {
        rightsVersion = "2.5";
        assertFalse(shown("en_US", true).contains("ranks.rights-version"));
        rightsVersion = "2.4";
        assertTrue(shown("en_US", true).contains("ranks.rights-version"), "but the doctor is");
    }

    private static String line(String language, String key) {
        return PlainTextComponentSerializer.plainText().serialize(ComponentMessages.render(
                RealMessages.load(language).get(MessageKey.of(key))));
    }

    /** Groups inherit ranks, so the group of the owner often has the one of the admins. */
    @ParameterizedTest
    @ValueSource(strings = {"en_US", "de_DE"})
    void whoeverSetsUpRanksHearsAboutTheirOwnFirst(String language) {
        String shown = shown(language, true);

        assertTrue(shown.contains("uarank.owner"), shown);
        assertTrue(shown.indexOf("uarank.owner") < shown.indexOf("uarank.moderator"), shown);
    }

    @Test
    void itSaysThatNobodyIsKnownAsOwner() {
        String line = line("en_US", "ranks.advice.no-owner");
        assertFalse(shown("en_US", true).contains(line), "there are no ranks yet");

        UUID helper = UUID.randomUUID();
        server.online.put(helper, Standing.HELPER);
        ranks.put(helper, "Mia");
        assertTrue(shown("en_US", true).contains(line));

        UUID owner = UUID.randomUUID();
        server.online.put(owner, Standing.OWNER);
        ranks.put(owner, "Olivia");
        assertFalse(shown("en_US", true).contains(line));
    }

    @Test
    void itSaysWhoCountsAsLessThanTheyAreBecauseOfARank() {
        UUID alex = UUID.randomUUID();
        server.online.put(alex, Standing.ADMIN);
        server.operators.put(alex, "Alex");
        ranks.put(alex, "Alex");
        UUID robin = UUID.randomUUID();
        server.online.put(robin, Standing.MODERATOR);
        server.everything.add(robin);
        ranks.put(robin, "Robin");
        UUID olivia = UUID.randomUUID();
        server.online.put(olivia, Standing.OWNER);
        server.operators.put(olivia, "Olivia");
        ranks.put(olivia, "Olivia");

        String shown = shown("en_US", true);

        assertTrue(shown.contains("Alex is an operator, but counts as Admin"), shown);
        assertTrue(shown.contains("Robin has every permission, but counts as Moderator"), shown);
        assertFalse(shown.contains("Olivia is"), shown);
        assertTrue(shown("de_DE", true).contains("Alex ist Operator, zählt wegen des Rangs aber als Admin"), shown);
    }

    private final FakeServer server = new FakeServer(null);
    private final Map<UUID, String> ranks = new HashMap<>();
    private String rightsVersion = RankRights.NEWEST.toString();
    /** The permissions of the extensions that are there, by how they begin. */
    private final List<String> installed = new ArrayList<>();

    private String shown(String language, boolean areProtected) {
        StaffRepository repository = mock(StaffRepository.class);
        when(repository.findAll()).thenReturn(CompletableFuture.completedFuture(List.of()));
        StaffDirectory staff = new StaffDirectory(repository, server, server.network, Clock.systemUTC(), Logger.getAnonymousLogger());
        staff.load();
        when(repository.save(any())).thenReturn(CompletableFuture.completedFuture(null));
        ranks.forEach((player, name) -> staff.saw(player, name, server.online.get(player), true));
        SettingsService settings = mock(SettingsService.class);
        when(settings.get(RanksSettings.PROTECT_OPERATORS)).thenReturn(areProtected);
        when(settings.get(RanksSettings.RIGHTS_VERSION)).thenReturn(rightsVersion);
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);
        CommandInvocation invocation = new CommandInvocation(console, Actor.console(), "admin ranks", List.of(),
                new CommandInvocation.CommandEnvironment(RealMessages.load(language), mock(ActionExecutor.class), new ImmediateScheduler(),
                        Logger.getAnonymousLogger()));
        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            new RanksCommand(staff, server.network, settings, node -> installed.stream().anyMatch(node.value()::startsWith)).execute(invocation);
        }
        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        verify(console, atLeastOnce()).sendMessage(sent.capture());
        return String.join("\n", sent.getAllValues().stream().map(PlainTextComponentSerializer.plainText()::serialize).toList());
    }
}
