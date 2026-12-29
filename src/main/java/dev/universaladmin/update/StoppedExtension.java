package dev.universaladmin.update;

/**
 * An extension that runs now and would not with the new UniversalAdmin, whose
 * release says so ({@link GitHubRelease#oldestExtension}).
 *
 * @param installed its version
 * @param oldest    the oldest one that runs with the new UniversalAdmin
 */
public record StoppedExtension(String name, String installed, String oldest) {
}
