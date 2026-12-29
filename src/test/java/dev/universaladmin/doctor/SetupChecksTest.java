package dev.universaladmin.doctor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.config.ServerSetting;
import dev.universaladmin.doctor.ServerFacts.PluginFact;
import dev.universaladmin.health.HealthResult;
import dev.universaladmin.health.HealthStatus;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.network.ProxySetup;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Who can join under whose name, and the other things that are a matter of how the server is set up. */
class SetupChecksTest {

    private static final ProxySetup ALONE = proxy(false, false, false);
    private static final ProxySetup BUNGEE_CORD = proxy(true, false, false);
    private static final ProxySetup VELOCITY = proxy(false, true, true);

    private static ProxySetup proxy(boolean bungeeCord, boolean velocity, boolean secret) {
        return new ProxySetup(bungeeCord, velocity, secret, new ServerSetting("settings.bungeecord", "spigot.yml", null));
    }

    private static ServerFacts offline(String... runningPlugins) {
        return new ServerFacts(false, "", 1, plugins(runningPlugins));
    }

    private static ServerFacts online(int operators, String... runningPlugins) {
        return new ServerFacts(true, "", operators, plugins(runningPlugins));
    }

    private static List<PluginFact> plugins(String... running) {
        return Arrays.stream(running).map(name -> new PluginFact(name, "1.0", true, false)).toList();
    }

    private static String login(ServerFacts facts, ProxySetup proxy) {
        return only(SetupChecks.login(facts, proxy));
    }

    private static String only(List<HealthResult> results) {
        assertEquals(1, results.size());
        return results.getFirst().status() + " " + results.getFirst().message();
    }

    @Test
    void aServerOnItsOwnHasToCheckTheAccounts() {
        assertEquals("OK doctor.login.ok", login(online(1), ALONE));
        assertEquals("FAIL doctor.login.offline", login(offline("Essentials"), ALONE));
    }

    /** Whoever reaches the port says who they are and is believed - an operator, for example. */
    @Test
    void bungeeCordModeIsOnlySafeIfNobodyElseReachesThePort() {
        assertEquals("WARN doctor.login.bungee", login(offline(), BUNGEE_CORD));
        assertEquals("OK doctor.login.bungee-guard", login(offline("BungeeGuard"), BUNGEE_CORD));
        for (String local : List.of("127.0.0.1", "localhost", "::1")) {
            assertEquals("OK doctor.login.bungee-local", login(new ServerFacts(false, local, 1, List.of()), BUNGEE_CORD));
        }
        assertEquals("WARN doctor.login.bungee", login(new ServerFacts(false, "10.0.0.5", 1, List.of()), BUNGEE_CORD),
                "a network of a host is not only ours");
    }

    @Test
    void velocityIsSafeWithItsSecretOnly() {
        assertEquals("OK doctor.login.velocity", login(offline(), VELOCITY));
        assertEquals("FAIL doctor.login.no-secret", login(offline(), proxy(false, true, false)));
        assertEquals("OK doctor.login.velocity", login(offline(), proxy(true, true, true)), "Velocity is asked first");
    }

    /** What the proxy does with the accounts is in its own files, on a machine this server cannot look at. */
    @Test
    void noGreenLineClaimsWhatTheProxyChecks() {
        MessageService messages = RealMessages.load("en_US");

        for (String key : List.of("velocity", "bungee-guard", "bungee-local")) {
            assertTrue(messages.get(MessageKey.of("doctor.login." + key)).contains("ccounts are checked is up to"), key);
        }
    }

    @Test
    void aServerThatChecksItselfLocksOutEverybodyBehindAProxy() {
        assertEquals("FAIL doctor.login.proxy-locked-out", login(online(1), VELOCITY));
        assertEquals("FAIL doctor.login.proxy-locked-out", login(online(1), BUNGEE_CORD));
        assertEquals(List.of("proxies.velocity.enabled", "config/paper-global.yml"), SetupChecks.login(online(1), VELOCITY).getFirst().arguments());
        assertEquals(List.of("settings.bungeecord", "spigot.yml"), SetupChecks.login(online(1), BUNGEE_CORD).getFirst().arguments(),
                "what to switch off is where this server has it");
        assertEquals("OK doctor.login.ok", login(online(1), proxy(false, true, false)), "Paper leaves that off");
    }

    @Test
    void aLoginPluginIsNoFault() {
        for (String name : List.of("AuthMe", "nLogin", "LoginSecurity", "OpeNLogin", "LibreLogin", "authme")) {
            assertEquals("OK doctor.login.plugin", login(offline("Essentials", name), ALONE), name);
        }
        assertEquals(List.of("AuthMe"), SetupChecks.login(offline("AuthMe"), ALONE).getFirst().arguments());
        assertEquals("FAIL doctor.login.offline",
                login(new ServerFacts(false, "", 1, List.of(new PluginFact("AuthMe", "5.6", false, false))), ALONE), "one that does not run is none");
    }

    /** It asks for the password of a name, but whoever comes past the proxy brings the UUID of an operator under any other name. */
    @Test
    void behindBungeeCordALoginPluginDoesNotCloseThePort() {
        assertEquals("WARN doctor.login.bungee", login(offline("AuthMe"), BUNGEE_CORD));
        assertEquals("OK doctor.login.bungee-guard", login(offline("AuthMe", "BungeeGuard"), BUNGEE_CORD));
        assertEquals("OK doctor.login.bungee-local",
                login(new ServerFacts(false, "127.0.0.1", 1, List.of(new PluginFact("AuthMe", "5.6", true, false))), BUNGEE_CORD));
        assertEquals("OK doctor.login.velocity", login(offline("AuthMe"), VELOCITY));
        assertEquals("FAIL doctor.login.no-secret", login(offline("AuthMe"), proxy(false, true, false)));
    }

    /** The advice alone would take every inventory from a server that has been running for a year. */
    @Test
    void theAdviceToSwitchOnlineModeOnNamesWhatItCosts() {
        String english = RealMessages.load("en_US").get(MessageKey.of("doctor.login.offline"));
        String german = RealMessages.load("de_DE").get(MessageKey.of("doctor.login.offline"));

        for (String word : List.of("UUIDs", "inventories", "bans", "ranks", "backup")) {
            assertTrue(english.contains(word), word);
        }
        for (String word : List.of("UUIDs", "Inventare", "Bans", "Ränge", "Backup")) {
            assertTrue(german.contains(word), word);
        }
    }

    /** One that is cut off in the middle has lost what to do. */
    @Test
    void theLongTextsAreShownToTheirEnd() {
        for (String language : List.of("en_US", "de_DE")) {
            DoctorTexts texts = DoctorTexts.forViewer(RealMessages.load(language));
            for (String key : List.of("login.offline", "login.bungee", "login.proxy-locked-out", "login.no-secret", "database.no-answer",
                    "config.broken", "config.ignored-database", "config.ignored-database-later")) {
                String text = texts.plain(MessageKey.of("doctor." + key));
                assertFalse(text.endsWith("..."), () -> language + " " + key + " has " + text.length() + " letters or more");
            }
        }
    }

    @Test
    void anUpdateThatWaitsAndOneThatIsOnlyKnownAreHints() {
        assertEquals("OK doctor.update.ok", only(SetupChecks.update(Map.of(), Map.of())));

        HealthResult waiting = SetupChecks.update(Map.of("UniversalAdmin", "2.6.0", "Discord", "1.4.0"), Map.of()).getFirst();
        assertEquals("doctor.update.restart", waiting.message().value());
        assertEquals(List.of("Discord 1.4.0, UniversalAdmin 2.6.0"), waiting.arguments());

        List<HealthResult> both = SetupChecks.update(Map.of("Discord", "1.4.0"), Map.of("UniversalAdmin", "3.0.0"));
        assertEquals(List.of("doctor.update.restart", "doctor.update.available"),
                both.stream().map(result -> result.message().value()).toList());
        assertEquals(HealthStatus.WARN, both.get(1).status());
        assertEquals(List.of("UniversalAdmin 3.0.0"), both.get(1).arguments());
    }

    @Test
    void anAuditLogThatIsOffIsAHint() {
        assertEquals("OK doctor.audit.ok", only(SetupChecks.audit(true)));
        assertEquals("WARN doctor.audit.off", only(SetupChecks.audit(false)));
    }

    /** Four friends who trust each other did nothing wrong, and a line that never goes away is not read any more. */
    @Test
    void onlyABiggerTeamIsToldAboutPermissionPlugins() {
        assertEquals("OK doctor.permissions.not-needed", only(SetupChecks.permissions(online(4, "Essentials"))));
        assertEquals("WARN doctor.permissions.only-operators", only(SetupChecks.permissions(online(5, "Essentials"))));
        assertEquals("WARN doctor.permissions.only-operators",
                only(SetupChecks.permissions(new ServerFacts(true, "", 5, List.of(new PluginFact("LuckPerms", "5.5", false, false))))),
                "one that does not run is none");

        HealthResult present = SetupChecks.permissions(online(9, "LuckPerms")).getFirst();
        assertEquals(HealthStatus.OK, present.status());
        assertEquals(List.of("LuckPerms", 9), present.arguments());
    }
}
