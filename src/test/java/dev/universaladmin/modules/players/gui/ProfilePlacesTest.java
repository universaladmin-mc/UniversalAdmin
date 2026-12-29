package dev.universaladmin.modules.players.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ProfilePlacesTest {

    /** For a player on another server these two stand in for the same thing on this one. */
    private static final Set<String> STAND_INS = Set.of("core:network.location", "core:network.bring");

    private static final List<Integer> OF_THE_PAGE = List.of(ProfilePlaces.STATE, ProfilePlaces.RECORD_LABEL, ProfilePlaces.WHERE, ProfilePlaces.GO_LABEL,
            ProfilePlaces.TIMES, ProfilePlaces.PUNISH_LABEL, ProfilePlaces.BODY, ProfilePlaces.HELP_LABEL, ProfilePlaces.TELEPORT,
            ProfilePlaces.INVENTORY, ProfilePlaces.ENDER_CHEST, ProfilePlaces.EFFECTS, ProfilePlaces.BRING, ProfilePlaces.HEAL, ProfilePlaces.FEED,
            ProfilePlaces.FLY, ProfilePlaces.ACTIONS, ProfilePlaces.FIRST_OTHER, ProfilePlaces.LAST_OTHER, ProfilePlaces.PREVIOUS, ProfilePlaces.UUID,
            ProfilePlaces.IP_ADDRESS, ProfilePlaces.NEXT);

    @Test
    void everyButtonHasAPlaceOfItsOwn() {
        Set<Integer> taken = new HashSet<>(OF_THE_PAGE);
        assertEquals(OF_THE_PAGE.size(), taken.size());
        for (Map.Entry<String, Integer> place : ProfilePlaces.all().entrySet()) {
            assertTrue(STAND_INS.contains(place.getKey()) == !taken.add(place.getValue()), place.toString());
        }
    }

    @Test
    void whatDoesNotFitIsBehindTheLastButton() {
        assertEquals(0, ProfilePlaces.shown(List.of()));
        assertEquals(2, ProfilePlaces.shown(Collections.nCopies(2, "")));
        assertEquals(1, ProfilePlaces.shown(Collections.nCopies(3, "")));
        assertEquals(1, ProfilePlaces.shown(Collections.nCopies(9, "")));
    }
}
