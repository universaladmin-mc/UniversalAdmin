package dev.universaladmin.modules.moderation.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.moderation.PunishmentQuery;
import dev.universaladmin.modules.moderation.PunishmentType;
import dev.universaladmin.modules.moderation.gui.PunishmentFilter.Kind;
import dev.universaladmin.modules.moderation.gui.PunishmentFilter.Standing;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PunishmentFilterTest {

    private static final PlayerRef ALINA = new PlayerRef(UUID.randomUUID(), "Alina_B");
    private static final PlayerRef MOD = new PlayerRef(UUID.randomUUID(), "Jonas_Mod");

    /** Every warning ever was among the "active punishments", and between them the two bans that mattered. */
    @Test
    void aWarningHoldsNobodyBack() {
        PunishmentQuery inForce = PunishmentFilter.NONE.standing(Standing.IN_FORCE).query(36, 0);

        assertEquals(Boolean.TRUE, inForce.active());
        assertFalse(inForce.types().contains(PunishmentType.WARN));
        assertFalse(inForce.types().contains(PunishmentType.KICK));
        assertTrue(inForce.types().containsAll(List.of(PunishmentType.TEMP_BAN, PunishmentType.IP_BAN, PunishmentType.MUTE, PunishmentType.FREEZE)));
        // Asked for on their own, they are those that count.
        assertEquals(Set.of(PunishmentType.WARN), PunishmentFilter.NONE.of(Kind.WARNINGS).standing(Standing.IN_FORCE).query(36, 0).types());
    }

    @Test
    void thePartsAddUp() {
        PunishmentQuery query = PunishmentFilter.NONE.of(Kind.MUTES).about(ALINA).by(MOD).standing(Standing.OVER).searching(" spam ").query(36, 72);

        assertEquals(new PunishmentQuery(ALINA.id(), MOD.id(), Set.of(PunishmentType.MUTE, PunishmentType.TEMP_MUTE), false, "spam", 36, 72), query);
    }

    @Test
    void anEmptySearchFindsEverything() {
        assertNull(PunishmentFilter.NONE.searching("  ").text());
        assertEquals(PunishmentFilter.NONE, PunishmentFilter.NONE.searching("spam").searching(null));
        assertEquals(new PunishmentQuery(null, null, null, 36), PunishmentFilter.NONE.query(36, 0));
    }

    @Test
    void theButtonSaysWhatIsSet() {
        PunishmentFilter filter = PunishmentFilter.NONE.of(Kind.WARNINGS).about(ALINA).by(MOD).standing(Standing.IN_FORCE);

        assertEquals(List.of("Verwarnungen", "Alina_B", "von Jonas_Mod", "gilt gerade"), PunishmentFilterPage.parts(RealMessages.load("de_DE"), filter));
        assertEquals(List.of(), PunishmentFilterPage.parts(RealMessages.load("de_DE"), PunishmentFilter.NONE));
    }
}
