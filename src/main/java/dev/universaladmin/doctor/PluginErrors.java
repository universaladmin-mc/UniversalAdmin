package dev.universaladmin.doctor;

import com.destroystokyo.paper.event.server.ServerExceptionEvent;
import com.destroystokyo.paper.exception.ServerCommandException;
import com.destroystokyo.paper.exception.ServerException;
import com.destroystokyo.paper.exception.ServerPluginException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

/**
 * Counts the errors of every plugin in the last 24 hours: what the server
 * catches in listeners, tasks, plugin messages and while a plugin starts.
 *
 * <p>Not among them: commands typed by a player or in the console. The server
 * reports those nowhere but in the log, there is only an event for a command
 * that another plugin runs with {@code Bukkit.dispatchCommand}. Neither is
 * what a plugin catches and logs itself. A line in the log does not say who
 * wrote it.
 */
public final class PluginErrors implements Listener {

    private static final Duration REMEMBERED = Duration.ofHours(24);

    /**
     * @param plugin its name
     * @param last   the class of the last one, e.g. {@code NullPointerException}
     */
    record Count(String plugin, long errors, String last, Instant when) {
    }

    /** What one plugin did, counted by the hour. */
    private static final class History {

        private final TreeMap<Long, Long> perHour = new TreeMap<>();
        private String last;
        private Instant when;

        private synchronized void add(String error, Instant now) {
            perHour.merge(hour(now), 1L, Long::sum);
            last = error;
            when = now;
            forget(now);
        }

        private synchronized Count count(String plugin, Instant now) {
            forget(now);
            return new Count(plugin, perHour.values().stream().mapToLong(Long::longValue).sum(), last, when);
        }

        private void forget(Instant now) {
            perHour.headMap(hour(now.minus(REMEMBERED)), true).clear();
        }

        private static long hour(Instant time) {
            return time.getEpochSecond() / Duration.ofHours(1).toSeconds();
        }
    }

    private final Map<String, History> plugins = new ConcurrentHashMap<>();
    private final Clock clock;

    public PluginErrors(Clock clock) {
        this.clock = clock;
    }

    /** Not only on the main thread. Must not throw: that would be another error. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onException(ServerExceptionEvent event) {
        Plugin plugin = culprit(event.getException());
        if (plugin == null) {
            return;
        }
        Throwable error = event.getException().getCause() != null ? event.getException().getCause() : event.getException();
        plugins.computeIfAbsent(plugin.getName(), name -> new History()).add(error.getClass().getSimpleName(), clock.instant());
    }

    private static Plugin culprit(ServerException exception) {
        return switch (exception) {
            case ServerPluginException byPlugin -> byPlugin.getResponsiblePlugin();
            case ServerCommandException byCommand when byCommand.getCommand() instanceof PluginIdentifiableCommand command ->
                    command.getPlugin();
            default -> null;
        };
    }

    /** Most errors first. A plugin that has been quiet for a day is not in here any more. */
    List<Count> counts() {
        Instant now = clock.instant();
        return plugins.entrySet().stream()
                .map(plugin -> plugin.getValue().count(plugin.getKey(), now))
                .filter(count -> count.errors() > 0)
                .sorted(Comparator.comparingLong(Count::errors).reversed().thenComparing(Count::plugin))
                .toList();
    }
}
