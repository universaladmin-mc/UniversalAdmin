package dev.universaladmin.update;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A {@code MAJOR.MINOR[.PATCH][-PRERELEASE]} version, ordered per SemVer 2.0
 * (an extension may leave the end away - {@code 1.2} is {@code 1.2.0}, and a
 * plain {@code 3} is {@code 3.0.0}):
 * a pre-release sorts before its release ({@code 1.0.0-alpha.5 < 1.0.0}),
 * numeric pre-release identifiers compare numerically
 * ({@code alpha.2 < alpha.10}). Used so the update check only ever offers an
 * actually <i>newer</i> release - never a "downgrade" to an older one, e.g.
 * when a server runs a development build.
 */
record SemanticVersion(long major, long minor, long patch, List<String> preRelease) implements Comparable<SemanticVersion> {

    private static final Pattern PATTERN = Pattern.compile(
            "^v?(\\d{1,18})(?:\\.(\\d{1,18})(?:\\.(\\d{1,18}))?(?:-([0-9A-Za-z.-]+))?(?:\\+.*)?)?$");

    SemanticVersion {
        preRelease = List.copyOf(preRelease);
    }

    static Optional<SemanticVersion> parse(String text) {
        Matcher matcher = PATTERN.matcher(text == null ? "" : text.trim());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        List<String> pre = new ArrayList<>();
        if (matcher.group(4) != null) {
            pre.addAll(List.of(matcher.group(4).split("\\.")));
        }
        return Optional.of(new SemanticVersion(
                Long.parseLong(matcher.group(1)), numberOrZero(matcher.group(2)), numberOrZero(matcher.group(3)), pre));
    }

    private static long numberOrZero(String digits) {
        return digits == null ? 0 : Long.parseLong(digits);
    }

    /**
     * Whether {@code candidate} is newer than {@code current}. If either
     * cannot be parsed, falls back to "different means newer": what GitHub
     * calls the latest release usually is, and an extension that numbers its
     * versions another way would never hear of one otherwise. Nothing is
     * installed on its own because of that, see {@link #sameMajor}.
     */
    static boolean isNewer(String candidate, String current) {
        Optional<SemanticVersion> a = parse(candidate);
        Optional<SemanticVersion> b = parse(current);
        if (a.isEmpty() || b.isEmpty()) {
            return !String.valueOf(candidate).equals(current);
        }
        return a.get().compareTo(b.get()) > 0;
    }

    /**
     * Whether both versions share their major version - what an automatic
     * update stays within unless the release says otherwise (see
     * {@link GitHubRelease#installsOnItsOwnOver}). {@code false} if either
     * cannot be parsed.
     */
    static boolean sameMajor(String a, String b) {
        Optional<SemanticVersion> first = parse(a);
        Optional<SemanticVersion> second = parse(b);
        return first.isPresent() && second.isPresent() && first.get().major() == second.get().major();
    }

    /** Whether both name the same version, {@code 1.2} and {@code 1.2.0} for example. */
    static boolean isSame(String a, String b) {
        Optional<SemanticVersion> first = parse(a);
        Optional<SemanticVersion> second = parse(b);
        return first.isPresent() && second.isPresent() ? first.get().compareTo(second.get()) == 0 : a.equals(b);
    }

    /** Whether {@code version} is {@code minimum} or newer. {@code false} if either cannot be parsed. */
    static boolean isAtLeast(String version, String minimum) {
        Optional<SemanticVersion> a = parse(version);
        Optional<SemanticVersion> b = parse(minimum);
        return a.isPresent() && b.isPresent() && a.get().compareTo(b.get()) >= 0;
    }

    /** Whether {@code version} is known to be older than {@code minimum}. {@code false} if either cannot be parsed. */
    static boolean isOlder(String version, String minimum) {
        Optional<SemanticVersion> a = parse(version);
        Optional<SemanticVersion> b = parse(minimum);
        return a.isPresent() && b.isPresent() && a.get().compareTo(b.get()) < 0;
    }

    @Override
    public int compareTo(SemanticVersion other) {
        int result = Long.compare(major, other.major);
        if (result == 0) {
            result = Long.compare(minor, other.minor);
        }
        if (result == 0) {
            result = Long.compare(patch, other.patch);
        }
        if (result != 0) {
            return result;
        }
        if (preRelease.isEmpty() || other.preRelease.isEmpty()) {
            // A release outranks any pre-release of the same version.
            return Boolean.compare(preRelease.isEmpty(), other.preRelease.isEmpty());
        }
        for (int i = 0; i < Math.min(preRelease.size(), other.preRelease.size()); i++) {
            int identifier = compareIdentifier(preRelease.get(i), other.preRelease.get(i));
            if (identifier != 0) {
                return identifier;
            }
        }
        return Integer.compare(preRelease.size(), other.preRelease.size());
    }

    private static int compareIdentifier(String a, String b) {
        boolean numericA = isNumber(a);
        boolean numericB = isNumber(b);
        if (numericA && numericB) {
            return new BigInteger(a).compareTo(new BigInteger(b));
        }
        if (numericA != numericB) {
            return numericA ? -1 : 1;
        }
        return a.compareTo(b);
    }

    private static boolean isNumber(String identifier) {
        return !identifier.isEmpty() && identifier.chars().allMatch(Character::isDigit);
    }
}
