package dev.universaladmin.modules.moderation.notes;

import dev.universaladmin.permission.TopStaff;
import java.util.UUID;

/**
 * Notes about a member of staff are for the others: what somebody reads about
 * themselves nobody writes down. {@link TopStaff} is excepted, as with a
 * report about oneself - they have every note anyway.
 *
 * <p>Whoever is refused is not told either whether there are any.
 */
public final class NoteAccess {

    private final TopStaff topStaff;

    public NoteAccess(TopStaff topStaff) {
        this.topStaff = topStaff;
    }

    /** @param staffId who wants to see the notes about {@code targetId}; {@code null} for the console */
    public boolean isRefused(UUID targetId, UUID staffId) {
        return targetId.equals(staffId) && !topStaff.includes(staffId);
    }
}
