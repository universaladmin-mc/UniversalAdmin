package dev.universaladmin.modules.reports;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * What a staff member wrote down while working on a report ("checked the
 * chests, waiting for his answer"), for whoever goes on with it. Only staff
 * see it.
 *
 * @param id       database id; {@code 0} until saved
 * @param authorId {@code null} when written from the console
 */
public record ReportComment(long id, long reportId, UUID authorId, String authorName, String text, Instant createdAt) {

    public ReportComment {
        Objects.requireNonNull(authorName, "authorName");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(createdAt, "createdAt");
    }
}
