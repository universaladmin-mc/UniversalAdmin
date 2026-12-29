package dev.universaladmin.modules.chat.protection;

import java.util.Locale;

/** Where a player wrote something. */
public enum Surface {

    CHAT,
    /** A private message or {@code /me}. */
    COMMAND,
    SIGN,
    BOOK,
    /** The name of an item, given on an anvil. */
    ANVIL;

    /** Whether it is a conversation - with messages that can repeat, flood and shout. */
    public boolean conversation() {
        return this == CHAT || this == COMMAND;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The surface with this {@link #id}, {@link #CHAT} for one this version does not know. */
    public static Surface byId(String id) {
        for (Surface surface : values()) {
            if (surface.id().equals(id)) {
                return surface;
            }
        }
        return CHAT;
    }
}
