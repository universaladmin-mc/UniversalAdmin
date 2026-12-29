package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class AndMoreTest {

    private final MessageService messages = RealMessages.load("en_US");

    @Test
    void aFewNamesAreAllThere() {
        assertEquals("Anna, ben, Carl", AndMore.names(messages, List.of("Carl", "ben", "Anna")));
        assertEquals("", AndMore.names(messages, List.of()));
    }

    @Test
    void ofManyNamesTheRestIsCounted() {
        List<String> names = IntStream.rangeClosed(1, 65).mapToObj("Player%02d"::formatted).toList();

        String line = AndMore.names(messages, names);

        assertTrue(line.startsWith("Player01, Player02,"), line);
        assertTrue(line.endsWith("Player20 and 45 more"), line);
    }
}
