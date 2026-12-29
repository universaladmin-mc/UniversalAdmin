package dev.universaladmin.update;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Reads {@code GET /repos/{owner}/{repo}/releases/latest} from the public
 * GitHub REST API - unauthenticated (this plugin has no GitHub token to use,
 * and doesn't need one for a public repository's own release list), over
 * the JDK's built-in HTTP client ({@link LimitedHttp}), same reasoning as
 * {@code telemetry.HttpTelemetryClient}: no new dependency, short timeouts.
 * Redirects are followed: GitHub answers with one when a repository moved
 * (as UniversalAdmin's did to the {@code universaladmin-mc} organization),
 * and the update check should keep working after such a move.
 *
 * <p>GitHub's unauthenticated rate limit (60 requests/hour per IP) is far
 * above anything a periodic check every few hours could ever hit - see
 * {@link UpdateCheckScheduler}.
 */
public final class HttpGitHubReleaseClient implements GitHubReleaseClient {

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration COMPLETE_WITHIN = Duration.ofSeconds(30);
    /** The longest notes GitHub allows and hundreds of files are not half of it. */
    private static final int MOST_MEGABYTES = 8;

    private final URI endpoint;
    private final String userAgent;
    private final LimitedHttp http = new LimitedHttp();

    /** @param repository {@code "owner/name"} on GitHub */
    public HttpGitHubReleaseClient(String repository, String universalAdminVersion) {
        this.endpoint = URI.create("https://api.github.com/repos/" + repository + "/releases/latest");
        this.userAgent = "UniversalAdmin/" + Objects.requireNonNull(universalAdminVersion, "universalAdminVersion");
    }

    @Override
    public GitHubRelease fetchLatest() throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", userAgent)
                .GET()
                .build();

        HttpResponse<byte[]> response = http.get(request, COMPLETE_WITHIN, MOST_MEGABYTES);
        int status = response.statusCode();
        if (status < 200 || status >= 300) {
            throw failureFor(status);
        }
        return toRelease(new String(response.body(), StandardCharsets.UTF_8));
    }

    /** What a non-2xx answer of the releases endpoint means, in words a server owner can act on. */
    static UpdateException failureFor(int status) {
        return switch (status) {
            // A repository without a published release (or one that does not exist).
            case 404 -> new UpdateException("no release published yet (HTTP 404)", UpdateProblem.Reason.NO_RELEASE);
            // Unauthenticated requests share 60 per hour per IP address.
            case 403, 429 -> new UpdateException(
                    "GitHub's request limit for this address is used up - try again within the hour (HTTP " + status + ")",
                    UpdateProblem.Reason.LIMIT);
            default -> new UpdateException("GitHub releases endpoint returned HTTP " + status,
                    UpdateProblem.Reason.STATUS, Integer.toString(status));
        };
    }

    private static UpdateException unreadable(String message) {
        return new UpdateException(message, UpdateProblem.Reason.OTHER, message);
    }

    /** Package-visible for {@code HttpGitHubReleaseClientTest} - avoids a real HTTP call to exercise the parsing itself. */
    static GitHubRelease toRelease(String body) throws IOException {
        Object parsed;
        try {
            parsed = Json.parse(body);
        } catch (RuntimeException e) {
            throw unreadable("Could not parse the GitHub releases response as JSON: " + e.getMessage());
        }
        if (!(parsed instanceof Map<?, ?> root)) {
            throw unreadable("Unexpected GitHub releases response shape (not a JSON object).");
        }
        String tagName = requireString(root, "tag_name");
        String htmlUrl = requireString(root, "html_url");
        boolean prerelease = Boolean.TRUE.equals(root.get("prerelease"));
        List<ReleaseAsset> assets = parseAssets(root.get("assets"));
        return new GitHubRelease(tagName, htmlUrl, prerelease, assets);
    }

    private static List<ReleaseAsset> parseAssets(Object rawAssets) throws IOException {
        if (!(rawAssets instanceof List<?> list)) {
            throw unreadable("Unexpected GitHub releases response shape (\"assets\" is not an array).");
        }
        List<ReleaseAsset> assets = new ArrayList<>();
        for (Object entry : list) {
            if (!(entry instanceof Map<?, ?> assetMap)) {
                throw unreadable("Unexpected GitHub releases response shape (an asset entry is not an object).");
            }
            assets.add(new ReleaseAsset(requireString(assetMap, "name"), requireString(assetMap, "browser_download_url"), stamp(assetMap)));
        }
        return assets;
    }

    /** The file behind an asset cannot be changed, only deleted and uploaded again - which gives it another id. */
    private static String stamp(Map<?, ?> asset) {
        return Stream.of("id", "updated_at", "size", "digest").map(asset::get).filter(Objects::nonNull)
                .map(String::valueOf).collect(Collectors.joining(" "));
    }

    private static String requireString(Map<?, ?> map, String key) throws IOException {
        Object value = map.get(key);
        if (!(value instanceof String string)) {
            throw unreadable("Unexpected GitHub releases response shape (\"" + key + "\" is missing or not a string).");
        }
        return string;
    }

    public void close() {
        http.close();
    }
}
