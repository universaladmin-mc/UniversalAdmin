package dev.universaladmin.modules.worlds;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class WorldFormatTest {

    @Test
    void numbersAreWrittenOutWithoutGrouping() {
        assertEquals("12000", WorldFormat.number(12000));
        assertEquals("-1234", WorldFormat.number(-1234));
        assertEquals("59999968", WorldFormat.number(5.9999968E7));
        assertEquals("0", WorldFormat.number(0));
    }

    @Test
    void aSmallDamageIsShownAsItIs() {
        assertEquals("0.25", WorldFormat.number(0.25));
        assertEquals("0.2", WorldFormat.number(0.2));
    }

    @Test
    void aPositionFitsTheFormField() {
        assertEquals("-12345678.988", WorldFormat.number(-12345678.98765432));
    }
}
