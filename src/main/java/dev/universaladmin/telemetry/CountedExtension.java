package dev.universaladmin.telemetry;

import dev.universaladmin.update.UpdateTarget;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An official extension that is running here. Told by where its updates come
 * from: the project's own organization on GitHub. An extension from anywhere
 * else is never counted.
 *
 * @param pluginId the name of its repository, e.g. {@code universaladmin-tab}
 * @param version  its own
 */
public record CountedExtension(String pluginId, String version) {

    /** The backend leaves every id that starts like this out of its totals, because UniversalAdmin already counted the server. */
    private static final Pattern OFFICIAL = Pattern.compile("universaladmin-mc/(universaladmin-[a-z0-9-]{1,40})");

    /** Empty for UniversalAdmin itself and for extensions by others. */
    public static Optional<CountedExtension> of(UpdateTarget target) {
        Matcher official = OFFICIAL.matcher(target.repository().toLowerCase(Locale.ROOT));
        return official.matches() ? Optional.of(new CountedExtension(official.group(1), target.currentVersion())) : Optional.empty();
    }
}
