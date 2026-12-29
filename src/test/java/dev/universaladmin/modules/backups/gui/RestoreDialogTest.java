package dev.universaladmin.modules.backups.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class RestoreDialogTest {

    /** Dying in the nether and being asked back in the overworld is the ordinary case, and no reason to warn. */
    @Test
    void aWorldAndItsDimensionsShareOneInventory() {
        assertEquals("world", RestoreDialog.withoutDimension("world_nether"));
        assertEquals("world", RestoreDialog.withoutDimension("world_the_end"));
        assertEquals("world", RestoreDialog.withoutDimension("world"));
        assertNotEquals(RestoreDialog.withoutDimension("world_nether"), RestoreDialog.withoutDimension("creative"));
    }
}
