package dev.universaladmin.update;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The handful of fields this plugin actually reads from a GitHub Releases
 * API response - not a full mirror of that API's shape. {@code tagName} is
 * expected to be {@code "v" + <the SemVer version>} (see
 * docs/release/releasing.md) - {@link #version()} strips the leading
 * {@code v}.
 */
public record GitHubRelease(String tagName, String htmlUrl, boolean prerelease, List<ReleaseAsset> assets) {

    /**
     * A release asset named {@code auto-update-from-<version>.txt} says: this
     * release may install itself over {@code <version>} and everything newer,
     * although its major version is another one. The name is the message, the
     * asset is never downloaded. See docs/release/releasing.md.
     */
    static final String AUTO_UPDATE_FROM_PREFIX = "auto-update-from-";
    /**
     * An asset of an extension's release named
     * {@code needs-universaladmin-<version>.txt} says: this release does not
     * start with a UniversalAdmin older than {@code <version>}. As above, the
     * name is the message: known before anything is downloaded.
     */
    static final String NEEDS_UNIVERSALADMIN_PREFIX = "needs-universaladmin-";
    /**
     * The other way round, an asset of a UniversalAdmin release named
     * {@code needs-universaladmin-tab-<version>.txt} says: older versions of
     * this extension do not run with it. Only for the extensions of this
     * project ({@link OfficialExtensions}).
     */
    private static final String NEEDS_PREFIX = "needs-";
    private static final String MARKER_SUFFIX = ".txt";

    public String version() {
        return tagName.startsWith("v") ? tagName.substring(1) : tagName;
    }

    /**
     * The plugin jar named {@code prefix + version + ".jar"}. Matched by name,
     * never "the first jar": a UniversalAdmin release also carries the API,
     * its sources and javadoc, and the extensions.
     */
    public Optional<ReleaseAsset> jarAsset(String prefix) {
        String name = prefix + version() + ".jar";
        return assets.stream().filter(asset -> asset.name().equals(name)).findFirst();
    }

    /**
     * Whether a server running {@code currentVersion} may take this release
     * without a staff member asking for it: within the same major version
     * always, across one only if the release says so
     * ({@link #AUTO_UPDATE_FROM_PREFIX}). A release that says nothing - or
     * something unreadable - waits for {@code /admin update}.
     */
    public boolean installsOnItsOwnOver(String currentVersion) {
        if (SemanticVersion.sameMajor(version(), currentVersion)) {
            return true;
        }
        return strictest(markers(AUTO_UPDATE_FROM_PREFIX)).filter(oldest -> SemanticVersion.isAtLeast(currentVersion, oldest)).isPresent();
    }

    /**
     * The oldest UniversalAdmin this release runs with
     * ({@link #NEEDS_UNIVERSALADMIN_PREFIX}), empty if it does not say. What
     * is no version is returned as it is: no UniversalAdmin is new enough for
     * it, so nothing is installed that may not start.
     */
    public Optional<String> neededUniversalAdmin() {
        return strictest(markers(NEEDS_UNIVERSALADMIN_PREFIX));
    }

    /**
     * The oldest version of an extension that runs with this release of
     * UniversalAdmin, empty if it does not say - which is not a promise that
     * every version does. What is no version says nothing.
     *
     * @param extension the name of its repository, {@link OfficialExtensions#idOf}
     */
    Optional<String> oldestExtension(String extension) {
        return strictest(markers(NEEDS_PREFIX + extension + "-").filter(version -> SemanticVersion.parse(version).isPresent()));
    }

    /** There is one file of a kind. If a mistake left two, the one that is harder to meet counts: what cannot be read, or the highest. */
    private static Optional<String> strictest(Stream<String> versions) {
        return versions.reduce((one, other) -> SemanticVersion.isAtLeast(one, other) || SemanticVersion.parse(one).isEmpty() ? one : other);
    }

    /** What stands between {@code prefix} and {@code .txt} in the names of the assets. */
    private Stream<String> markers(String prefix) {
        return assets.stream()
                .map(ReleaseAsset::name)
                .filter(name -> name.startsWith(prefix) && name.endsWith(MARKER_SUFFIX))
                .map(name -> name.substring(prefix.length(), name.length() - MARKER_SUFFIX.length()));
    }

    /**
     * Whether what would be installed is what {@code before} said: somebody
     * can upload another jar without giving the release another version.
     */
    boolean hasTheSameJarAs(GitHubRelease before, String prefix) {
        return jarAsset(prefix).equals(before.jarAsset(prefix))
                && jarAsset(prefix).flatMap(this::sha256Of).equals(before.jarAsset(prefix).flatMap(before::sha256Of));
    }

    /** The checksum file published next to {@code jar} ({@code <jar>.sha256}), if any - see {@code release.yml}. */
    public Optional<ReleaseAsset> sha256Of(ReleaseAsset jar) {
        String name = jar.name() + ".sha256";
        return assets.stream().filter(asset -> asset.name().equals(name)).findFirst();
    }
}
