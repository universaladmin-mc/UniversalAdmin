package dev.universaladmin.modules.chat.protection;

import java.util.Locale;

/** What happens to a message a {@link ProtectionRule} found something in. */
public enum Reaction {

    /** It is sent without the offending part: stars, lower case, fewer letters. */
    REPLACE,
    /** It is not sent, and the player is told why. */
    BLOCK,
    /** It is sent as it is; only the violation counts (and staff are told, if the rule does that). */
    ALLOW;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The reaction with this {@link #id}, {@link #BLOCK} for one this version does not know. */
    public static Reaction byId(String id) {
        for (Reaction reaction : values()) {
            if (reaction.id().equals(id)) {
                return reaction;
            }
        }
        return BLOCK;
    }
}
