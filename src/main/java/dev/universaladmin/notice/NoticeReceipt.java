package dev.universaladmin.notice;

import java.time.Instant;

/**
 * Whether a player has seen a notice.
 *
 * @param seenAt      when it was shown to them, {@code null}: not yet
 * @param confirmedAt when they clicked "Understood" as well, or {@code null}
 */
public record NoticeReceipt(Instant seenAt, Instant confirmedAt) {

    public boolean seen() {
        return seenAt != null;
    }

    public boolean confirmed() {
        return confirmedAt != null;
    }
}
