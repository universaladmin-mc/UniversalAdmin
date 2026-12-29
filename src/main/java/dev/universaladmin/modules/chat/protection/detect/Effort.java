package dev.universaladmin.modules.chat.protection.detect;

import java.util.HashMap;
import java.util.Map;

/**
 * What one check of the word list may still cost, and what it already knows.
 * One for everything somebody writes at once: all pages of a book share it,
 * because they are checked in one go on the main thread. Whatever is left
 * when it is used up goes through unchecked - a book made to be expensive is
 * no reason to stop the server.
 *
 * <p>Counted in characters looked at. An ordinary message needs a few
 * thousand, a book filled to the last page about a million. For one thread.
 */
public final class Effort {

    /** About 20 ms on an ordinary computer. */
    static final int LIMIT = 2_000_000;

    private int left;
    private BlockedWords list;
    private final Map<String, String> plain = new HashMap<>();
    private final Map<String, String> disguised = new HashMap<>();

    public Effort() {
        this(LIMIT);
    }

    Effort(int limit) {
        this.left = limit;
    }

    void spend(int characters) {
        left -= characters;
    }

    int left() {
        return Math.max(0, left);
    }

    boolean exhausted() {
        return left <= 0;
    }

    /** The entries found for words as typed, by word; an empty one for "none". Books repeat themselves, and so do spammers. */
    Map<String, String> plain(BlockedWords words) {
        forget(words);
        return plain;
    }

    /** The same for words with digits, symbols or masked letters. */
    Map<String, String> disguised(BlockedWords words) {
        forget(words);
        return disguised;
    }

    /** The list can be read again between two pages. */
    private void forget(BlockedWords words) {
        if (list != words) {
            list = words;
            plain.clear();
            disguised.clear();
        }
    }
}
