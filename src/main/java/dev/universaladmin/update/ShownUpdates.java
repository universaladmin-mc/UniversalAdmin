package dev.universaladmin.update;

import dev.universaladmin.action.Actor;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The list everybody was shown last. A confirmation installs what is in it and
 * nothing else, and only for ten minutes: whoever clicks an old button in the
 * chat an hour later has forgotten what it said.
 */
public final class ShownUpdates {

    static final Duration VALID = Duration.ofMinutes(10);

    private final Clock clock;
    private final Map<String, UpdateList> shown = new ConcurrentHashMap<>();

    public ShownUpdates(Clock clock) {
        this.clock = clock;
    }

    void remember(Actor actor, UpdateList list) {
        shown.values().removeIf(this::isOld);
        shown.put(key(actor), list);
    }

    /** What {@code actor} can confirm, empty if they have not looked in the last ten minutes. */
    public Optional<UpdateList> of(Actor actor) {
        return Optional.ofNullable(shown.get(key(actor))).filter(list -> !isOld(list));
    }

    private boolean isOld(UpdateList list) {
        return list.at().plus(VALID).isBefore(clock.instant());
    }

    /** The console is one person, and so is everybody with a name of their own outside the game. */
    private static String key(Actor actor) {
        return actor.playerId() != null ? actor.playerId().toString() : actor.type() + ":" + actor.displayName();
    }
}
