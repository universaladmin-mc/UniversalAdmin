package dev.universaladmin.modules.ranks;

import java.util.Comparator;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The version of UniversalAdmin a server has the rights of its staff ranks from, such as {@code 2.4}. */
public record RightsVersion(int major, int minor) implements Comparable<RightsVersion> {

    private static final Pattern FORMAT = Pattern.compile("(\\d{1,4})\\.(\\d{1,4})");
    private static final Comparator<RightsVersion> ORDER =
            Comparator.comparingInt(RightsVersion::major).thenComparingInt(RightsVersion::minor);

    public static Optional<RightsVersion> parse(String text) {
        Matcher parts = FORMAT.matcher(text.trim());
        return parts.matches() ? Optional.of(new RightsVersion(Integer.parseInt(parts.group(1)), Integer.parseInt(parts.group(2))))
                : Optional.empty();
    }

    @Override
    public int compareTo(RightsVersion other) {
        return ORDER.compare(this, other);
    }

    @Override
    public String toString() {
        return major + "." + minor;
    }
}
