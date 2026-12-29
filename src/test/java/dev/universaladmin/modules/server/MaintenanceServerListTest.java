package dev.universaladmin.modules.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.destroystokyo.paper.event.server.PaperServerListPingEvent;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.time.Instant;
import java.util.Set;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.junit.jupiter.api.Test;

class MaintenanceServerListTest {

    private final MaintenanceService maintenance = mock(MaintenanceService.class);
    private final SettingsService settings = mock(SettingsService.class);
    private final MessageService messages = mock(MessageService.class);
    private final MaintenanceServerListEntry entry = new MaintenanceServerListEntry(maintenance, settings, messages);

    MaintenanceServerListTest() {
        when(messages.get(any(MessageKey.class))).thenAnswer(call -> switch (call.<MessageKey>getArgument(0).value()) {
            case "server.server-list.line-1" -> "<red>Title";
            case "server.server-list.line-2" -> "<gray>Back soon.";
            default -> "<red>Maintenance";
        });
        when(settings.get(CoreSettings.MAINTENANCE_SERVER_LIST)).thenReturn(true);
    }

    @Test
    void theTitleOfTheScreenComesFirstAndALineOfOursBelow() {
        inMaintenance("<red>Server is currently under maintenance.");

        assertEquals("§cServer is currently under maintenance.\n§7Back soon.", text());
        assertEquals("Maintenance", entry.current().orElseThrow().insteadOfCount());
    }

    @Test
    void aScreenOfSeveralLinesFillsBothAndKeepsItsColours() {
        inMaintenance("\n<gold><bold>New world</bold>\n\n  \nBack <white>at 8</white>\n<gray>discord.example.net");

        assertEquals("§6§lNew world\n§6Back §fat 8", text());
    }

    @Test
    void lineBreaksAndColoursInAnySpellingWork() {
        inMaintenance("§cClosed<newline><gradient:red:blue>until\neight</gradient>");

        String[] lines = text().split("\n");
        assertEquals(2, lines.length);
        assertEquals("§cClosed", lines[0]);
        assertEquals("until", lines[1].replaceAll("§.", ""));
    }

    @Test
    void aScreenWithoutTextLeavesOursAlone() {
        inMaintenance("  \n");

        assertEquals("§cTitle\n§7Back soon.", text());
    }

    @Test
    void theUsualEntryStaysWithoutMaintenanceAndWhenItIsSwitchedOff() {
        when(maintenance.current()).thenReturn(MaintenanceState.disabled());
        assertTrue(entry.current().isEmpty());

        inMaintenance("Closed");
        when(settings.get(CoreSettings.MAINTENANCE_SERVER_LIST)).thenReturn(false);
        PaperServerListPingEvent event = mock(PaperServerListPingEvent.class);
        new MaintenanceServerListListener(entry).onPing(event);
        verifyNoInteractions(event);
    }

    @Test
    void theAnswerOfTheServerGetsTheTextAndAProtocolNobodySpeaks() {
        inMaintenance("Closed");
        PaperServerListPingEvent event = mock(PaperServerListPingEvent.class);

        new MaintenanceServerListListener(entry).onPing(event);

        verify(event).motd(entry.current().orElseThrow().text());
        verify(event).setVersion("Maintenance");
        verify(event).setProtocolVersion(1);
    }

    private void inMaintenance(String screen) {
        when(maintenance.current()).thenReturn(new MaintenanceState(true, "secret reason", null, Set.of(), Instant.EPOCH, "test"));
        when(maintenance.kickMessage(MaintenanceScope.SERVER)).thenReturn(screen);
    }

    private String text() {
        return LegacyComponentSerializer.legacySection().serialize(entry.current().orElseThrow().text()).replace("§r", "");
    }
}
