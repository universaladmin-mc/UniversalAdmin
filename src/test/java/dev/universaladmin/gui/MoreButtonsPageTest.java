package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** With twelve extensions no row of the main menu is long enough. */
class MoreButtonsPageTest {

    @Test
    void whatDoesNotFitIsBehindTheLastPlace() {
        assertEquals(0, MoreButtonsPage.left(8, 8));
        assertEquals(2, MoreButtonsPage.left(9, 8), "the place of the eighth goes to \"More\"");
        assertEquals(5, MoreButtonsPage.left(12, 8));
        assertEquals(0, MoreButtonsPage.left(0, 0));
    }

    /** Twelve pages among the players' own seven pushed the administration, with settings and help, out of the menu. */
    @Test
    void everyGroupKeepsARowOfItsOwn() {
        assertArrayEquals(new int[] {1, 1, 1}, MoreButtonsPage.rows(new int[] {19, 6, 5}, 8, 3));
        assertArrayEquals(new int[] {1, 1, 1}, MoreButtonsPage.rows(new int[] {7, 6, 17}, 8, 3));
    }

    @Test
    void aGroupMayHaveTheRowsNobodyNeeds() {
        assertArrayEquals(new int[] {2, 0, 1}, MoreButtonsPage.rows(new int[] {19, 0, 5}, 8, 3));
        assertArrayEquals(new int[] {0, 3, 0}, MoreButtonsPage.rows(new int[] {0, 30, 0}, 8, 3));
        assertArrayEquals(new int[] {0, 1, 0}, MoreButtonsPage.rows(new int[] {0, 6, 0}, 8, 3));
        assertArrayEquals(new int[] {1, 0, 2}, MoreButtonsPage.rows(new int[] {3, 0, 16}, 8, 3));
    }
}
