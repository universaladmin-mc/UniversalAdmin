package dev.universaladmin.doctor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import dev.universaladmin.health.HealthResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.notification.StaffAlerts;
import dev.universaladmin.scheduler.ImmediateScheduler;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** Whoever looks after the server hears of a red line without having asked, once. */
class DoctorAlertTest {

    private static final HealthResult RED = HealthResult.fail("doctor.login.offline");
    private static final HealthResult YELLOW = HealthResult.warn("doctor.audit.off");
    private static final HealthResult GREEN = HealthResult.ok("doctor.update.ok");

    private final UUID mia = UUID.randomUUID();
    private final List<String> read = new ArrayList<>();
    private final List<Runnable> later = new ArrayList<>();
    private final StaffAlerts alerts = mock(StaffAlerts.class);
    private final Clock clock = mock(Clock.class);
    private Instant now = Instant.parse("2026-12-29T12:00:00Z");
    private HealthResult login = RED;
    private HealthResult disk = GREEN;
    private int runs;
    private MockedStatic<Bukkit> bukkit;
    private DoctorAlert alert;

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenAnswer(call -> now);
        when(alerts.wants(any(), any())).thenReturn(true);
        Plugin plugin = mock(Plugin.class);
        Server server = mock(Server.class);
        BukkitScheduler ticks = mock(BukkitScheduler.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(ticks);
        when(ticks.runTaskLater(any(Plugin.class), any(Runnable.class), anyLong())).thenAnswer(call -> {
            later.add(call.getArgument(1));
            return null;
        });
        DoctorService doctor = new DoctorService(() -> List.of(
                DoctorCheck.core("login", () -> {
                    runs++;
                    return List.of(login, login);
                }),
                DoctorCheck.core("disk", () -> List.of(disk)),
                DoctorCheck.core("audit", () -> List.of(YELLOW))), DoctorService.TIME_LIMIT, () -> false, Logger.getAnonymousLogger());
        alert = new DoctorAlert(plugin, doctor, alerts, new ImmediateScheduler(), RealMessages.load("en_US"), clock, Logger.getAnonymousLogger());
        bukkit = mockStatic(Bukkit.class);
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    private Player joins(Locale language) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(mia);
        when(player.locale()).thenReturn(language);
        doAnswer(call -> read.add(PlainTextComponentSerializer.plainText().serialize(call.getArgument(0))))
                .when(player).sendMessage(any(Component.class));
        bukkit.when(() -> Bukkit.getPlayer(mia)).thenReturn(player);
        alert.onJoin(new PlayerJoinEvent(player, Component.empty()));
        return player;
    }

    private void quits(Player player) {
        bukkit.when(() -> Bukkit.getPlayer(mia)).thenReturn(null);
        alert.onQuit(new PlayerQuitEvent(player, Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
    }

    private void aMomentPasses() {
        List.copyOf(later).forEach(Runnable::run);
        later.clear();
    }

    @Test
    void whatIsRedIsNamedOnce() {
        disk = HealthResult.fail("doctor.disk.almost-full", "1 MB", MessageKey.of("doctor.disk.server-folder"));
        Player player = joins(Locale.US);
        assertEquals(0, runs, "not in the crowd of a join");
        aMomentPasses();
        assertEquals(List.of("[Doctor] Something is wrong with this server: Login, Disk space [What to do]"), read);

        now = now.plusSeconds(3600);
        quits(player);
        joins(Locale.US);
        aMomentPasses();
        assertEquals(1, read.size(), "once per start of the server");
        assertEquals(1, runs, "and nothing is checked for somebody who knows");
    }

    @Test
    void itIsInTheLanguageOfTheReader() {
        joins(Locale.GERMANY);
        aMomentPasses();
        assertEquals(List.of("[Doctor] Mit diesem Server stimmt etwas nicht: Anmeldung [Was tun?]"), read);
    }

    @Test
    void aHintIsNoReasonToBotherAnybody() {
        login = GREEN;
        Player player = joins(Locale.US);
        aMomentPasses();
        assertEquals(List.of(), read);

        quits(player);
        login = RED;
        joins(Locale.US);
        aMomentPasses();
        assertEquals(1, read.size(), "nobody was told yet, so the next join is looked at, too");
    }

    @Test
    void whoSwitchedItOffHearsNothingAndCostsNothing() {
        when(alerts.wants(any(), any())).thenReturn(false);
        joins(Locale.US);
        aMomentPasses();
        assertEquals(List.of(), read);
        assertEquals(0, runs);
    }

    /** With AuthMe a stranger can join as the admin and is sent away without the password: then the admin still has to hear it. */
    @Test
    void whoIsGoneAgainRightAwayIsToldTheNextTime() {
        Player stranger = joins(Locale.US);
        aMomentPasses();
        now = now.plusSeconds(30);
        quits(stranger);
        joins(Locale.US);
        aMomentPasses();
        assertEquals(2, read.size());
    }

    @Test
    void whoLeftBeforeItWasTheirTurnIsNotAskedAbout() {
        quits(joins(Locale.US));
        aMomentPasses();
        assertEquals(List.of(), read);
        assertEquals(0, runs);
    }

    @Test
    void itHasASwitchWithItsTexts() {
        for (String language : List.of("en_US", "de_DE")) {
            assertTrue(RealMessages.load(language).has(DoctorAlert.KIND.name()), language);
            assertTrue(RealMessages.load(language).has(DoctorAlert.KIND.description()), language);
        }
        assertEquals("core:doctor", DoctorAlert.KIND.id().toString());
    }
}
