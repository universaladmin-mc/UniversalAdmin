package dev.universaladmin.modules.reports.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ReportPlacesTest {

    private static final List<Integer> OF_THE_PAGE = List.of(ReportPlaces.TARGET, ReportPlaces.REPORT_LABEL, ReportPlaces.REASON, ReportPlaces.REPORTER,
            ReportPlaces.MORE_REPORTS, ReportPlaces.STATUS, ReportPlaces.GO_LABEL, ReportPlaces.TO_PLACE, ReportPlaces.TO_PLAYER, ReportPlaces.INVENTORY,
            ReportPlaces.BRING, ReportPlaces.PUNISH_LABEL, ReportPlaces.OTHERS, ReportPlaces.HANDLE_LABEL, ReportPlaces.TAKE, ReportPlaces.GIVE,
            ReportPlaces.COMMENT, ReportPlaces.RESOLVE, ReportPlaces.REJECT, ReportPlaces.PREVIOUS, ReportPlaces.POSITION, ReportPlaces.NEXT);

    @Test
    void everyButtonHasAPlaceOfItsOwn() {
        Set<Integer> taken = new HashSet<>(OF_THE_PAGE);
        assertEquals(OF_THE_PAGE.size(), taken.size());
        for (Map.Entry<String, Integer> place : ReportPlaces.all().entrySet()) {
            // Only bringing somebody from another server stands in for bringing them on this one.
            assertTrue(place.getKey().equals("core:network.bring") == !taken.add(place.getValue()), place.toString());
        }
    }
}
