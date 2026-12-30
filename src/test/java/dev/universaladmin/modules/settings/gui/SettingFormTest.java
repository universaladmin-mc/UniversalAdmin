package dev.universaladmin.modules.settings.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import org.junit.jupiter.api.Test;

/** A long default ran out of the window at the right and pushed the text box after it. */
class SettingFormTest {

    @Test
    void aShortDefaultIsShownWhole() {
        assertEquals("30", SettingForm.shortened("30"));
        assertEquals("msg, tell, w, me, r, reply, mp", SettingForm.shortened("msg, tell, w, me, r, reply, mp"), "30 characters");
    }

    @Test
    void aLongListEndsAfterAnEntry() {
        assertEquals("msg, tell, w, me, r, ...", SettingForm.shortened("msg, tell, w, me, r, whisper, teammsg, tm"));
        assertEquals("VILLAGER, ...", SettingForm.shortened("VILLAGER, WANDERING_TRADER, ARMOR_STAND, ITEM_FRAME"));
    }

    @Test
    void aLongTextIsCut() {
        assertEquals("The server is closed for a ...", SettingForm.shortened("The server is closed for a while, please come back later."));
    }

    @Test
    void theLabelFitsIntoASmallWindowInBothLanguages() {
        for (String language : new String[] {"en_US", "de_DE"}) {
            MessageService messages = RealMessages.load(language);
            String label = messages.get(MessageKey.of("settings.gui.edit.reset"), SettingForm.shortened("X".repeat(500)));
            assertTrue(label.length() <= 60, language + ": " + label);
        }
    }
}
