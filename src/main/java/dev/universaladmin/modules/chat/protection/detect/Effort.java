package dev.universaladmin.modules.chat.protection.detect;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * What one check of the word list may still cost, and what it already knows.
 * One for everything somebody writes at once: all pages of a book share it,
 * because they are checked in one go on the main thread. Whatever is left
 * when it is used up goes through unchecked - a book made to be expensive is
 * no reason to stop the server.
 *
 * <p>Counted in characters looked at. An ordinary message needs a few
 * thousand, a book filled to the last page about a million. What looking at
 * one costs is up to the owner's list, though - a regular expression may
 * compare it with hundreds of others - so there is a time limit as well. The
 * clock starts with the first {@value #STEPS} characters: an ordinary message
 * is done before it matters, however slow a server is that just started.
 *
 * <p>For one thread.
 */
public final class Effort {

    /** About 20 ms on an ordinary computer. */
    static final int LIMIT = 2_000_000;

    /** One tick. */
    static final long NANOS = 50_000_000;
    /** After so many characters it looks at the clock again. */
    static final int STEPS = 2_000;

    private final LongSupplier clock;
    private int left;
    private int sinceClock;
    private boolean started;
    private long startedAt;
    private boolean outOfTime;
    private BlockedWords list;
    private final Map<String, String> plain = new HashMap<>();
    private final Map<String, String> disguised = new HashMap<>();

    public Effort() {
        this(LIMIT);
    }

    Effort(int limit) {
        this(limit, System::nanoTime);
    }

    Effort(int limit, LongSupplier clock) {
        this.left = limit;
        this.clock = clock;
    }

    void spend(int characters) {
        left -= characters;
        sinceClock += characters;
        if (sinceClock >= STEPS) {
            sinceClock = 0;
            long now = clock.getAsLong();
            startedAt = started ? startedAt : now;
            started = true;
            outOfTime |= now - startedAt > NANOS;
        }
    }

    /** Whether nothing more is looked at, because either is used up. */
    public boolean exhausted() {
        return left <= 0 || outOfTime;
    }

    boolean outOfTime() {
        return outOfTime;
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
