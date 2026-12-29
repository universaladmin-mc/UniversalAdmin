package dev.universaladmin.modules.server.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The times on offer: the usual ones, and the server's own countdown if it is another one. */
class StopFormTest {

    @Test
    void theUsualTimes() {
        assertEquals(List.of(0, 60, 300, 600), StopForm.offered(60));
        assertEquals(List.of(0, 60, 300, 600), StopForm.offered(0));
    }

    @Test
    void theConfiguredCountdownIsOneOfThem() {
        assertEquals(List.of(0, 30, 60, 300, 600), StopForm.offered(30));
        assertEquals(List.of(0, 60, 300, 600, 900), StopForm.offered(900));
    }
}
