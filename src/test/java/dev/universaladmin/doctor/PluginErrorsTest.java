package dev.universaladmin.doctor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import com.destroystokyo.paper.event.server.ServerExceptionEvent;
import com.destroystokyo.paper.exception.ServerCommandException;
import com.destroystokyo.paper.exception.ServerException;
import com.destroystokyo.paper.exception.ServerInternalException;
import com.destroystokyo.paper.exception.ServerPluginEnableDisableException;
import dev.universaladmin.health.HealthResult;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

class PluginErrorsTest {

    private static final Instant NOW = Instant.parse("2026-12-29T12:00:00Z");

    private final PluginErrors errors = new PluginErrors(Clock.fixed(NOW, ZoneOffset.UTC));

    private static Plugin plugin(String name) {
        Plugin plugin = mock(Plugin.class);
        when(plugin.getName()).thenReturn(name);
        return plugin;
    }

    private void thrown(ServerException exception) {
        ServerExceptionEvent event = mock(ServerExceptionEvent.class);
        when(event.getException()).thenReturn(exception);
        errors.onException(event);
    }

    private void thrownBy(String plugin, Throwable error) {
        thrown(new ServerPluginEnableDisableException(error, plugin(plugin)));
    }

    @Test
    void countsPerPluginMostFirstWithTheLastError() {
        thrownBy("Shop", new NullPointerException());
        for (int i = 0; i < 3; i++) {
            thrownBy("Homes", new IllegalStateException());
        }
        thrownBy("Homes", new NullPointerException());

        assertEquals(List.of(new PluginErrors.Count("Homes", 4, "NullPointerException", NOW),
                new PluginErrors.Count("Shop", 1, "NullPointerException", NOW)), errors.counts());
    }

    @Test
    void theCommandOfAPluginCountsForThatPlugin() {
        Plugin shop = plugin("Shop");
        Command command = mock(Command.class, withSettings().extraInterfaces(PluginIdentifiableCommand.class));
        when(((PluginIdentifiableCommand) command).getPlugin()).thenReturn(shop);

        thrown(new ServerCommandException(new NullPointerException(), command, mock(CommandSender.class), new String[0]));
        thrown(new ServerCommandException(new NullPointerException(), mock(Command.class), mock(CommandSender.class), new String[0]));

        assertEquals(List.of("Shop"), errors.counts().stream().map(PluginErrors.Count::plugin).toList());
    }

    @Test
    void errorsOfTheServerItselfAreNobodysFault() {
        thrown(new ServerInternalException("the server"));

        assertTrue(errors.counts().isEmpty());
    }

    @Test
    void theCheckListsTheWorstPluginsAndSaysHowManyMoreThereAre() throws Exception {
        for (int i = 1; i <= 10; i++) {
            thrownBy("Plugin" + i, new IllegalStateException());
        }
        thrownBy("Plugin10", new IllegalStateException());
        ServerFacts facts = new ServerFacts(true, 0, List.of());

        List<HealthResult> lines = new PluginCheck(() -> facts, errors, Clock.fixed(NOW.plusSeconds(150), ZoneOffset.UTC)).run();

        assertEquals(9, lines.size());
        assertEquals("doctor.plugins.errors", lines.getFirst().message().value());
        assertEquals(List.of("Plugin10", 2L, "IllegalStateException", "2m"), lines.getFirst().arguments());
        assertEquals("doctor.plugins.errors-more", lines.getLast().message().value());
        assertEquals(List.of(2), lines.getLast().arguments());
    }
}
