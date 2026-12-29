package dev.universaladmin.update;

import java.util.List;
import java.util.Optional;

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
    private static final String AUTO_UPDATE_FROM_SUFFIX = ".txt";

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
        return assets.stream()
                .map(ReleaseAsset::name)
                .filter(name -> name.startsWith(AUTO_UPDATE_FROM_PREFIX) && name.endsWith(AUTO_UPDATE_FROM_SUFFIX))
                .map(name -> name.substring(AUTO_UPDATE_FROM_PREFIX.length(), name.length() - AUTO_UPDATE_FROM_SUFFIX.length()))
                .findFirst()
                .filter(oldest -> SemanticVersion.isAtLeast(currentVersion, oldest))
                .isPresent();
    }

    /** The checksum file published next to {@code jar} ({@code <jar>.sha256}), if any - see {@code release.yml}. */
    public Optional<ReleaseAsset> sha256Of(ReleaseAsset jar) {
        String name = jar.name() + ".sha256";
        return assets.stream().filter(asset -> asset.name().equals(name)).findFirst();
    }
}
