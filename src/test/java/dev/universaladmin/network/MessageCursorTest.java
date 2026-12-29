package dev.universaladmin.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.network.NetworkRepository.MessageRow;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class MessageCursorTest {

    private static final Instant NOON = Instant.parse("2026-01-01T12:00:00Z");

    private final MessageCursor cursor = new MessageCursor();

    private static MessageRow message(long id, Instant createdAt, String source) {
        return new MessageRow(id, createdAt, source, null, "topic", "{}");
    }

    private static List<MessageRow> messages(long... ids) {
        List<MessageRow> rows = new ArrayList<>();
        for (long id : ids) {
            rows.add(message(id, NOON.plusSeconds(id), "lobby"));
        }
        return rows;
    }

    private static List<Long> ids(List<MessageRow> rows) {
        return rows.stream().map(MessageRow::id).toList();
    }

    @Test
    void messagesFromBeforeTheStartAreNotReplayed() {
        assertFalse(cursor.started());
        cursor.start(300);
        assertTrue(cursor.started());
        assertEquals(100, cursor.from());

        // The first read looks back and finds what the others were told in the last minutes.
        assertEquals(List.of(301L), ids(cursor.accept(messages(299, 300, 301))));
        // Visible late although its id is lower: still new.
        assertEquals(List.of(298L, 302L), ids(cursor.accept(messages(298, 299, 300, 301, 302))));
    }

    @Test
    void eachMessageIsHandledOnce() {
        cursor.start(0);
        assertEquals(List.of(1L, 2L), ids(cursor.accept(messages(1, 2))));
        assertEquals(List.of(3L), ids(cursor.accept(messages(1, 2, 3))));
        assertEquals(List.of(), ids(cursor.accept(messages(1, 2, 3))));
    }

    @Test
    void idsThatStartOverAreReadFromTheBeginning() {
        cursor.start(5000);
        cursor.accept(messages(5001, 5002));

        cursor.noticeReset(0, cursor.newest()); // An empty table says nothing.
        assertEquals(4802, cursor.from());
        cursor.noticeReset(2, cursor.newest());

        assertEquals(0, cursor.from());
        assertEquals(List.of(1L, 2L), ids(cursor.accept(messages(1, 2))));
        assertEquals(List.of(3L), ids(cursor.accept(messages(1, 2, 3))));
    }

    @Test
    void aMessageThatArrivesWhileTheTableIsAskedIsNoReset() {
        cursor.start(5000);
        cursor.accept(messages(5001));
        long seen = cursor.newest();
        cursor.accept(messages(5001, 5002));

        cursor.noticeReset(5001, seen);

        assertEquals(4802, cursor.from());
    }

    @Test
    void theSameIdAfterStartingOverIsAnotherMessage() {
        cursor.start(0);
        cursor.accept(messages(1, 2, 3));

        cursor.noticeReset(1, cursor.newest());

        MessageRow reused = message(1, NOON.plusSeconds(3600), "lobby");
        assertEquals(List.of(reused), cursor.accept(List.of(reused)));
    }

    @Test
    void whatThisServerSentUnderItsOldNameIsNotAMessage() {
        cursor.start(0);
        cursor.renamed("server-25565", 2);

        List<MessageRow> fresh = cursor.accept(List.of(message(1, NOON, "server-25565"), message(2, NOON, "lobby"),
                message(3, NOON, "server-25565")));

        assertEquals(List.of(2L, 3L), ids(fresh), "another server may have the same name until the proxy tells it a better one");
    }
}
