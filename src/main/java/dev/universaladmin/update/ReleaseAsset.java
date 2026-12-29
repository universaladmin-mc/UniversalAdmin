package dev.universaladmin.update;

/**
 * One downloadable file attached to a {@link GitHubRelease}.
 *
 * @param stamp changes when somebody uploads another file under the same name, empty if GitHub did not say
 */
public record ReleaseAsset(String name, String downloadUrl, String stamp) {

    public ReleaseAsset(String name, String downloadUrl) {
        this(name, downloadUrl, "");
    }
}
