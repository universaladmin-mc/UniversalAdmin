package dev.universaladmin.modules.schedule.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.schedule.TaskRules;
import dev.universaladmin.network.NetworkService;
import java.util.Optional;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

/** The page of a task and its form say when every server on a database runs it and nobody could choose. */
class SharedDatabaseHintTest {

    @Test
    void onlyWithASharedDatabaseAndWithoutNetworkMode() {
        assertEquals(Optional.of("Every server on this database runs this task. For one server only, switch on network mode."),
                hint("en_US", true, false, null));
        assertEquals(Optional.of("Alle Server mit dieser Datenbank führen diese Aufgabe aus. Nur auf einem Server? Schalte den Netzwerkmodus ein."),
                hint("de_DE", true, false, null));

        assertEquals(Optional.empty(), hint("en_US", false, false, null), "a database of its own");
        assertEquals(Optional.empty(), hint("en_US", true, true, null), "in a network the form asks");
        assertEquals(Optional.empty(), hint("en_US", true, false, "lobby"), "from the time the network was on");
    }

    private static Optional<String> hint(String language, boolean sharedDatabase, boolean inNetwork, String server) {
        MessageService messages = RealMessages.load(language);
        NetworkService network = mock(NetworkService.class);
        when(network.enabled()).thenReturn(inNetwork);
        TaskRules rules = new TaskRules(null, null, network, sharedDatabase);
        return new ScheduleGui(null, messages, null, rules, null, null, network, null, null).sharedHint(server)
                .map(PlainTextComponentSerializer.plainText()::serialize);
    }
}
