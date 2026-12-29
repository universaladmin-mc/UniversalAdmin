package dev.universaladmin.doctor;

import com.destroystokyo.paper.event.server.ServerExceptionEvent;
import com.destroystokyo.paper.exception.ServerCommandException;
import com.destroystokyo.paper.exception.ServerException;
import com.destroystokyo.paper.exception.ServerPluginException;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

/**
 * Counts the errors of every plugin since the server started: what the server
 * catches in listeners, tasks, commands, plugin messages and while a plugin
 * starts. What a plugin catches and logs itself is not among them - only the
 * log would tell, and a line in there does not say who wrote it.
 */
public final class PluginErrors implements Listener {

    /**
     * @param plugin its name
     * @param last   the class of the last one, e.g. {@code NullPointerException}
     */
    record Count(String plugin, long errors, String last, Instant when) {
    }

    private final Map<String, Count> counts = new ConcurrentHashMap<>();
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
        counts.merge(plugin.getName(), new Count(plugin.getName(), 1, error.getClass().getSimpleName(), clock.instant()),
                (before, now) -> new Count(now.plugin(), before.errors() + 1, now.last(), now.when()));
    }

    private static Plugin culprit(ServerException exception) {
        return switch (exception) {
            case ServerPluginException byPlugin -> byPlugin.getResponsiblePlugin();
            case ServerCommandException byCommand when byCommand.getCommand() instanceof PluginIdentifiableCommand command ->
                    command.getPlugin();
            default -> null;
        };
    }

    /** Most errors first. */
    List<Count> counts() {
        return counts.values().stream()
                .sorted(Comparator.comparingLong(Count::errors).reversed().thenComparing(Count::plugin))
                .toList();
    }
}
