package dev.universaladmin.modules.chat.protection;

import dev.universaladmin.permission.PermissionNode;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * What the chat protection looks for. The order is the order the rules are
 * checked in: the gravest first, because the first one that blocks a message
 * is the reason its player is told.
 */
public enum ProtectionRule {

    /** Web addresses, invite links and IP addresses. */
    ADVERTISING("advertising", true, true, Reaction.BLOCK, true),
    /** The words of {@code blocked-words.txt}. */
    WORDS("words", true, true, Reaction.REPLACE, false),
    /** Many messages in a few seconds. */
    FLOOD("flood", false, false, Reaction.BLOCK, false),
    /** The same message, or nearly the same, again and again. */
    REPEAT("repeat", false, false, Reaction.BLOCK, false),
    /** One letter many times in a row. */
    STRETCHED("stretched-letters", false, true, Reaction.REPLACE, false),
    /** Shouting. */
    CAPS("caps", false, true, Reaction.REPLACE, false);

    private final String id;
    private final boolean written;
    private final boolean replaceable;
    private final Reaction defaultReaction;
    private final boolean notifiesByDefault;
    private final PermissionNode bypass;

    ProtectionRule(String id, boolean written, boolean replaceable, Reaction defaultReaction, boolean notifiesByDefault) {
        this.id = id;
        this.written = written;
        this.replaceable = replaceable;
        this.defaultReaction = defaultReaction;
        this.notifiesByDefault = notifiesByDefault;
        this.bypass = PermissionNode.core("chat.protection.bypass." + id);
    }

    /** The rule's name in {@code config.yml}, the language files, permissions and the database. */
    public String id() {
        return id;
    }

    /** Whether the rule also makes sense for signs, books and item names - a sign in capital letters is just a sign. */
    public boolean checksWrittenText() {
        return written;
    }

    /** Whether there is a milder form of the message to send instead of it. */
    public boolean canReplace() {
        return replaceable;
    }

    /** Whether nobody else may read what was replaced. The other rules only correct how something was written. */
    public boolean hidesOriginal() {
        return this == ADVERTISING || this == WORDS;
    }

    public Reaction defaultReaction() {
        return defaultReaction;
    }

    public boolean notifiesByDefault() {
        return notifiesByDefault;
    }

    /** Players with this permission are not checked by the rule. */
    public PermissionNode bypass() {
        return bypass;
    }

    public static Optional<ProtectionRule> byId(String id) {
        String wanted = id.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(rule -> rule.id.equals(wanted)).findFirst();
    }
}
