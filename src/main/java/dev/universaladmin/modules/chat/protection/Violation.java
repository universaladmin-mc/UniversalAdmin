package dev.universaladmin.modules.chat.protection;

import java.time.Instant;
import java.util.UUID;

/**
 * A message the chat protection found something in.
 *
 * @param id         0 until it is saved
 * @param server     where it happened, or {@code null} on a server without network mode
 * @param playerName the player's own name, also if they are nicked
 * @param shownName  the name the others saw - for staff who may not know who is behind a nick
 * @param text       what they wrote, as they wrote it
 * @param detail     what the rule found in it
 */
public record Violation(
        long id,
        String server,
        UUID playerId,
        String playerName,
        String shownName,
        ProtectionRule rule,
        Surface surface,
        Reaction reaction,
        String text,
        String detail,
        Instant createdAt) {
}
