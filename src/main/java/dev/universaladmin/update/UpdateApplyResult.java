package dev.universaladmin.update;

/**
 * What became of one plugin {@code /admin update confirm} was to install.
 *
 * @param name    the plugin - UniversalAdmin or an extension
 * @param version the version that was to be installed
 * @param problem why it was not, {@code null} if it is downloaded and waits for the restart
 */
public record UpdateApplyResult(String name, String version, UpdateProblem problem) {

    public boolean applied() {
        return problem == null;
    }
}
