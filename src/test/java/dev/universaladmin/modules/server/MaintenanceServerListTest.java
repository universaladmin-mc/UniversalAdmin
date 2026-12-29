package dev.universaladmin.modules.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.destroystokyo.paper.event.server.PaperServerListPingEvent;
import com.google.gson.Gson;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.junit.jupiter.api.Test;

class MaintenanceServerListTest {

    private static final String AT_THE_DOOR = "<yellow>We are working on it.<newline><gray>Try again later.";

    private final MaintenanceService maintenance = mock(MaintenanceService.class);
    private final SettingsService settings = mock(SettingsService.class);
    private final MessageService messages = mock(MessageService.class);
    private final MaintenanceServerListEntry entry = new MaintenanceServerListEntry(maintenance, settings, messages);

    MaintenanceServerListTest() {
        when(messages.get(any(MessageKey.class))).thenAnswer(call -> switch (call.<MessageKey>getArgument(0).value()) {
            case "server.server-list.line-1" -> "<red>Title";
            case "server.server-list.line-2" -> "<gray>Back soon.";
            case "server.maintenance.at-the-door" -> AT_THE_DOOR;
            default -> "<red>Maintenance";
        });
        when(settings.get(CoreSettings.MAINTENANCE_SERVER_LIST)).thenReturn(true);
    }

    @Test
    void theTitleOfTheScreenComesFirstAndALineOfOursBelow() {
        inMaintenance("<gold>New world");

        assertEquals("§6New world\n§7Back soon.", text());
        assertEquals("Maintenance", entry.current().orElseThrow().insteadOfCount());
    }

    /** What refused players read then has two lines of its own, but no title. */
    @Test
    void whileNobodyHasSetAMessageBothLinesComeFromTheLanguageFile() {
        inMaintenance(AT_THE_DOOR);

        assertEquals("§cTitle\n§7Back soon.", text());
    }

    /** The game refuses the whole answer for some of them, and the server looks as if it was off. */
    @Test
    void whatCannotBeClickedInAServerListIsLeftOut() {
        for (String tag : List.of("<click:open_file:/etc/passwd>", "<click:change_page:0>", "<click:open_url:'ftp://example.net'>",
                "<click:open_url:'https://example.net/a b'>", "<click:open_url:'https://example.net'>",
                "<hover:show_item:nonsense_item:1>", "<hover:show_text:Hello>", "<selector:'not one'>")) {
            inMaintenance("<gold>" + tag + "New world");

            assertEquals("§6New world\n§7Back soon.", text(), tag);
            String sent = GsonComponentSerializer.gson().serialize(entry.current().orElseThrow().text());
            assertFalse(sent.contains("click") || sent.contains("hover") || sent.contains("selector"), sent);
        }
    }

    /** The game sends no more than 32,767 characters, the server's icon among them. */
    @Test
    void aTextThatIsTooLongForTheAnswerIsCut() {
        for (String text : List.of("x".repeat(40_000), "\u2764".repeat(40_000), "\"<&".repeat(5_000),
                "<gradient:red:blue><bold>" + "ab".repeat(700) + "</gradient>\n<rainbow>" + "cd".repeat(700))) {
            inMaintenance(text);
            when(messages.get(any(MessageKey.class))).thenAnswer(call ->
                    call.getArgument(0).equals(DefaultMaintenanceService.AT_THE_DOOR) ? AT_THE_DOOR : text);

            MaintenanceServerListEntry.Entry shown = entry.current().orElseThrow();
            int length = new Gson().toJson(GsonComponentSerializer.gson().serializeToTree(shown.text())).length()
                    + new Gson().toJson(shown.insteadOfCount()).length();
            assertTrue(length <= 9_000, length + " characters for " + text.substring(0, 30));
            assertEquals(2, text().split("\n").length);
        }
    }

    @Test
    void aLongTextWithColoursThatFitsKeepsThem() {
        inMaintenance("<gradient:red:blue>" + "ab".repeat(60));

        assertTrue(text().startsWith("§c"), text());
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
