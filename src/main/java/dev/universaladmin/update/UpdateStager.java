package dev.universaladmin.update;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Puts a release's plugin jar where the server applies it at the next start
 * - {@link UpdateDownloader} in production, a fake in tests.
 */
@FunctionalInterface
public interface UpdateStager {

    /**
     * Downloads {@code target}'s jar from {@code release} and stages it.
     *
     * @param replaces whether the jar that waits for {@code target} is an earlier download. Any other stays as it is, and
     *                 nothing is staged
     * @return where it waits for the restart
     * @throws IOException if the release has no matching jar, the download fails, its checksum does not match or it
     *                     would not start on this server - nothing is staged then
     */
    Path stage(UpdateTarget target, GitHubRelease release, boolean replaces) throws IOException, InterruptedException;
}
