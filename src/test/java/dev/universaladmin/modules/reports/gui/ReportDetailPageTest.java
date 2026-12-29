package dev.universaladmin.modules.reports.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.PlayerMenuEntry;
import java.util.List;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

class ReportDetailPageTest {

    private final Player viewer = mock(Player.class);
    private final PlayerRef target = new PlayerRef(UUID.randomUUID(), "Alex");

    /** A "go to their server" button said "Online on ?" for somebody who is on this very server. */
    @Test
    void onlyButtonsThatFitTheReportedPlayerAreOffered() {
        PlayerMenuEntry always = entry(false, true);
        PlayerMenuEntry onlineOnly = entry(true, true);
        PlayerMenuEntry elsewhereOnly = entry(false, false);
        List<PlayerMenuEntry> entries = List.of(always, onlineOnly, elsewhereOnly);

        assertEquals(List.of(always, onlineOnly), ReportDetailPage.offered(entries, viewer, target, true));
        assertEquals(List.of(always), ReportDetailPage.offered(entries, viewer, target, false));
    }

    private static PlayerMenuEntry entry(boolean requiresOnline, boolean visible) {
        PlayerMenuEntry entry = mock(PlayerMenuEntry.class);
        when(entry.id()).thenReturn("myextension:button");
        when(entry.requiresOnline()).thenReturn(requiresOnline);
        when(entry.visible(any(), any())).thenReturn(visible);
        return entry;
    }
}
