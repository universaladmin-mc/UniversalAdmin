package dev.universaladmin.doctor;

import dev.universaladmin.command.builtin.CorePermissions;
import dev.universaladmin.health.HealthStatus;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.notification.AlertKind;
import dev.universaladmin.notification.CoreAlert;
import dev.universaladmin.notification.StaffAlerts;
import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

/**
 * Tells staff after they have joined that the doctor has a red line. A server
 * that anybody can join under any name works fine, so nobody would look.
 *
 * <p>Only what is red, and everybody once per start of the server: this is to
 * be noticed, not to be clicked away. The checks run for it, after the join
 * and off the main thread, so what is told is how it is now.
 */
final class DoctorAlert implements Listener {

    static final AlertKind KIND = CoreAlert.of("doctor", CorePermissions.DOCTOR, Material.BREWING_STAND);

    /** After the other lines of a join, the notice of an update included. */
    static final long DELAY_TICKS = 100;
    /** Whoever is gone sooner may not have read it, or was a stranger an auth plugin sent away: the next one under the name is told again. */
    static final Duration READ_AFTER = Duration.ofMinutes(1);

    private final Plugin plugin;
    private final DoctorService doctor;
    private final StaffAlerts alerts;
    private final TaskScheduler scheduler;
    private final MessageService messages;
    private final Clock clock;
    private final Logger logger;
    /** Main thread only. */
    private final Map<UUID, Instant> told = new HashMap<>();

    DoctorAlert(Plugin plugin, DoctorService doctor, StaffAlerts alerts, TaskScheduler scheduler, MessageService messages, Clock clock,
            Logger logger) {
        this.plugin = plugin;
        this.doctor = doctor;
        this.alerts = alerts;
        this.scheduler = scheduler;
        this.messages = messages;
        this.clock = clock;
        this.logger = logger;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (isToBeTold(player)) {
                scheduler.supplyAsync(doctor::examine).thenAccept(report -> found(player, report)).exceptionally(error -> {
                    logger.log(Level.FINE, "Nobody is told what the doctor found, the server stops", error);
                    return null;
                });
            }
        }, DELAY_TICKS);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        told.computeIfPresent(event.getPlayer().getUniqueId(),
                (id, when) -> clock.instant().isBefore(when.plus(READ_AFTER)) ? null : when);
    }

    /** Not {@code isOnline()}: that is true for a player who has logged in again since. */
    private boolean isToBeTold(Player player) {
        return Bukkit.getPlayer(player.getUniqueId()) == player && !told.containsKey(player.getUniqueId()) && alerts.wants(player, KIND);
    }

    private void found(Player player, DoctorReport report) {
        List<DoctorLine> red = report.with(HealthStatus.FAIL);
        if (!red.isEmpty()) {
            scheduler.runOnMainThread(() -> tell(player, red));
        }
    }

    /** Only what it is about. The whole text is on the page, and whoever just joined may still have to enter a password. */
    private void tell(Player player, List<DoctorLine> red) {
        if (!isToBeTold(player)) {
            return;
        }
        told.put(player.getUniqueId(), clock.instant());
        String about = LocaleScope.call(messages.localeOf(player), () -> {
            DoctorTexts texts = DoctorTexts.forViewer(messages);
            return red.stream().map(texts::name).distinct().collect(Collectors.joining(", "));
        });
        player.sendMessage(ComponentMessages.render(messages.get(player, MessageKey.of("doctor.join-alert"), about)));
    }
}
