package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.universaladmin.gui.ConfirmationDialog.DangerLevel;
import dev.universaladmin.localization.ComponentMessages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.junit.jupiter.api.Test;

/** The button that confirms says it in its own colour. */
class ConfirmationDialogTest {

    @Test
    void theNameOfTheButtonHasTheColourOfItsWool() {
        assertEquals("§aConfirm", label("<green>Confirm", DangerLevel.NORMAL));
        assertEquals("§eConfirm", label("<green>Confirm", DangerLevel.WARNING));
        assertEquals("§cConfirm", label("<green>Confirm", DangerLevel.DANGEROUS));
        assertEquals("§cDelete", label("Delete", DangerLevel.DANGEROUS));
    }

    @Test
    void allPartsOfItDoAndTheRestOfTheStyleStays() {
        assertEquals("§cBan for 1 day", label("<gold>Ban for <white>1 day", DangerLevel.DANGEROUS));
        assertEquals("§c§lDelete", label("<green><bold>Delete", DangerLevel.DANGEROUS));
        Component text = ConfirmationDialog.inOneColour(Component.text("Delete"), NamedTextColor.RED);
        assertEquals(Component.text("Delete", NamedTextColor.RED), text);
    }

    private static String label(String text, DangerLevel danger) {
        return LegacyComponentSerializer.legacySection().serialize(
                ConfirmationDialog.inOneColour(ComponentMessages.render(text), ConfirmationDialog.labelColour(danger)));
    }
}
