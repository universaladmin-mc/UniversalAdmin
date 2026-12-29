package dev.universaladmin.modules.chat.protection;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Test;

class MessageComponentsTest {

    @Test
    void changesPlainText() {
        Component result = MessageComponents.apply(Component.text("you badword you"), List.of(List.of(new TextEdit(4, 11, "*******"))));

        assertEquals(Component.text("you ******* you"), result);
    }

    @Test
    void keepsColoursAndEventsOfEveryPart() {
        ClickEvent click = ClickEvent.suggestCommand("/msg Notch ");
        Component message = Component.text("you ", NamedTextColor.GRAY)
                .append(Component.text("bad", NamedTextColor.RED).clickEvent(click))
                .append(Component.text("word you", NamedTextColor.BLUE));

        Component result = MessageComponents.apply(message, List.of(List.of(new TextEdit(4, 11, "*******"))));

        assertEquals(Component.text("you ", NamedTextColor.GRAY)
                .append(Component.text("***", NamedTextColor.RED).clickEvent(click))
                .append(Component.text("**** you", NamedTextColor.BLUE)), result);
    }

    @Test
    void cutsAcrossTwoParts() {
        Component message = Component.text("noooo").append(Component.text("ooooo way", NamedTextColor.RED));

        Component result = MessageComponents.apply(message, List.of(List.of(new TextEdit(4, 10, ""))));

        assertEquals("nooo way", MessageComponents.plain(result));
        assertEquals(Component.text("nooo").append(Component.text(" way", NamedTextColor.RED)), result);
    }

    @Test
    void eachRuleWorksOnWhatTheOneBeforeLeft() {
        Component result = MessageComponents.apply(Component.text("BAD NOOOOO"), List.of(
                List.of(new TextEdit(0, 3, "***")),
                List.of(new TextEdit(7, 10, "")),
                List.of(new TextEdit(0, 7, "*** noo"))));

        assertEquals("*** noo", MessageComponents.plain(result));
    }

    @Test
    void aMessageThatIsNotOnlyTextBecomesThePlainResult() {
        Component message = Component.translatable("some.key", "badword").append(Component.text(" you"));

        Component result = MessageComponents.apply(message, List.of(List.of(new TextEdit(0, 7, "*******"))));

        assertEquals(Component.text("******* you"), result);
    }
}
