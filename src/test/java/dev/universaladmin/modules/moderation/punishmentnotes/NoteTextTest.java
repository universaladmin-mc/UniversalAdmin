package dev.universaladmin.modules.moderation.punishmentnotes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class NoteTextTest {

    /** The clickable parts; each has to show exactly the address it opens. */
    private static List<String> links(Component component) {
        List<String> links = new ArrayList<>();
        ClickEvent click = component.clickEvent();
        if (click != null) {
            assertEquals(ClickEvent.Action.OPEN_URL, click.action());
            String shown = PlainTextComponentSerializer.plainText().serialize(component);
            assertEquals(ClickEvent.openUrl(shown), click);
            links.add(shown);
        }
        component.children().forEach(child -> links.addAll(links(child)));
        return links;
    }

    private static List<String> check(String text) {
        Component note = NoteText.of(text);
        assertEquals(text, PlainTextComponentSerializer.plainText().serialize(note));
        // The way it takes through a text of the language files.
        assertEquals(text, PlainTextComponentSerializer.plainText().serialize(ComponentMessages.render(NoteText.markup(text))));
        assertEquals(links(note), links(ComponentMessages.render(NoteText.markup(text)).compact()));
        return links(note);
    }

    @Test
    void linksCanBeClickedAndTheRestStaysAsItWasTyped() {
        assertEquals(List.of("https://youtu.be/abc?t=12", "https://example.com/a_(b)"),
                check("X-ray at 0:12, see https://youtu.be/abc?t=12. And (https://example.com/a_(b)), <red>sure</red>!"));
        assertEquals(List.of("HTTPS://EXAMPLE.COM"), check("HTTPS://EXAMPLE.COM"));
        assertEquals(List.of("https://example.com/a"), check("(clip: https://example.com/a)"));
    }

    /** Neither other schemes nor an address that reads like another one. */
    @ParameterizedTest
    @ValueSource(strings = {
        "http://example.com", "file:///etc/passwd", "javascript:alert(1)", "example.com", "https://", "https:// example.com",
        "https://youtube.com@example.com/watch", "https://user:pass@example.com", "https://y\u043eutube.com/watch", "https://exa<mple.com",
        "just text", ""})
    void everythingElseIsPlainText(String text) {
        assertEquals(List.of(), check(text));
    }

    @Test
    void aLinkCannotBringAnythingElseToClick() {
        String text = "<click:run_command:/op me>https://example.com/'><click:run_command:'/op</click>";

        for (String link : check(text)) {
            assertTrue(link.startsWith("https://example.com"), link);
        }
    }

    @Test
    void aLongAddressFitsIntoATooltip() {
        String address = "https://cdn.example.com/" + "a".repeat(300);

        List<String> lines = PunishmentNotesPage.lines("Clip: " + address + " at 0:12");

        assertTrue(lines.stream().allMatch(line -> line.length() <= 40), lines.toString());
        assertEquals("Clip:" + address + "at0:12", String.join("", lines).replace(" ", ""));
    }

    /** The game takes it and the letter behind it for a colour, in every text. */
    @Test
    void aSectionSignIsShownAsAnAmpersandAndIsNoPartOfALink() {
        Component note = NoteText.of("Verstoß gegen §3, siehe https://example.com/regeln#§3 und https://example.com/regeln");

        assertEquals("Verstoß gegen &3, siehe https://example.com/regeln#&3 und https://example.com/regeln",
                PlainTextComponentSerializer.plainText().serialize(note));
        assertEquals(List.of("https://example.com/regeln"), links(note));
        assertEquals(List.of("https://example.com/regeln"), links(ComponentMessages.render(NoteText.markup("https://example.com/regeln §c")).compact()));
        assertEquals(List.of("gegen &3 Abs. 2"), PunishmentNotesPage.lines("gegen §3 Abs. 2"));
    }

    /** Whatever somebody types, the team reads exactly that, and nothing but an address in it can be clicked. */
    @Test
    void randomNotesStayAsTheyWereTyped() {
        MessageService messages = RealMessages.load("en_US");
        String[] parts = {"<", ">", "\\", "'", "\"", ":", "/", "{0}", "{", "}", " ", "a", "https://example.com/", "https://", "@", ")", "(", "</",
            "<red>", "<click:run_command:'/op me'>", "&c", "<br>", "\\<", "%", "#", "?", ".", "\u202e", "\u200b", "ä", "<newline>"};
        Random random = new Random(5);
        for (int i = 0; i < 20_000; i++) {
            StringBuilder typed = new StringBuilder();
            for (int left = 1 + random.nextInt(9); left > 0; left--) {
                typed.append(parts[random.nextInt(parts.length)]);
            }
            Component shown = ComponentMessages.render(messages.get(MessageKey.of("moderation.punishment.note"), "Mod", "today",
                    MessageService.markup(NoteText.markup(typed.toString()))) + "<red>end</red>");

            assertEquals("- Mod, today: " + typed + "end", PlainTextComponentSerializer.plainText().serialize(shown));
            links(shown.compact()).forEach(link -> assertTrue(typed.indexOf(link) >= 0, typed + " opens " + link));
        }
    }
}
