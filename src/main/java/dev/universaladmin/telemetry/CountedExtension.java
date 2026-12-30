package dev.universaladmin.telemetry;

import dev.universaladmin.update.OfficialExtensions;
import dev.universaladmin.update.UpdateTarget;
import java.util.Optional;

/**
 * An official extension that is running here. Told by where it says itself
 * that its updates come from: the project's own organization on GitHub. An
 * extension from anywhere else is never counted. Neither is one that names
 * nothing and is only {@link UpdateTarget#recognized recognized} by its name and
 * its package - somebody's own version of an extension has both.
 *
 * @param pluginId the name of its repository, e.g. {@code universaladmin-tab}. The backend leaves every id that starts
 *                 with {@code universaladmin-} out of its totals, because UniversalAdmin already counted the server
 * @param version  its own
 */
public record CountedExtension(String pluginId, String version) {

    /** Empty for UniversalAdmin itself, for extensions by others and for one that is switched off. */
    public static Optional<CountedExtension> of(UpdateTarget target) {
        return target.running() && !target.recognized()
                ? OfficialExtensions.idOf(target.repository()).map(id -> new CountedExtension(id, target.currentVersion()))
                : Optional.empty();
    }
}
