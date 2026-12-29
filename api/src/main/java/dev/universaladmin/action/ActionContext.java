package dev.universaladmin.action;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import java.util.Objects;
import java.util.UUID;

/**
 * Per-invocation context passed to {@link Action#execute}: who ({@link Actor})
 * and how ({@link Source}). Intentionally small beyond that; if actions later
 * need a locale, a correlation/request id for tracing across the web API,
 * etc., they get added here rather than to the {@link Action} signature.
 *
 * @param asked the player the actor asked for, by the name they used - what an
 *              answer calls them, see {@link #nameFor}; {@code null} if that
 *              is not known. Since 2.6
 */
public record ActionContext(Actor actor, Source source, PlayerRef asked) {

    public ActionContext {
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(source, "source");
    }

    public ActionContext(Actor actor, Source source) {
        this(actor, source, null);
    }

    /**
     * What to call a player in the result: {@code realName}, unless they have
     * a nick the actor may not look behind. Then it is the name the actor used
     * for them, or else the nick.
     *
     * @since 2.6
     */
    public String nameFor(UUID playerId, String realName) {
        return asked != null && asked.id().equals(playerId) && !PlayerNames.mayKnow(actor, playerId)
                ? asked.name() : PlayerNames.shownTo(actor, playerId, realName);
    }

    /**
     * Whether the actor asked for a nicked player by the real name without
     * being allowed to know that they are here - for an action on somebody who
     * is online, which then has to say that they are not.
     *
     * @since 2.6
     */
    public boolean hides(UUID playerId) {
        return asked != null && asked.id().equals(playerId) && PlayerNames.hiddenFrom(actor, asked);
    }
}
