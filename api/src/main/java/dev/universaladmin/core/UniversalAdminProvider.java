package dev.universaladmin.core;

import java.util.Optional;

/**
 * Static access to the running {@link UniversalAdmin} platform for code that
 * is not a module - most importantly an extension plugin's {@code onEnable}.
 * The same instance is also registered in Bukkit's {@code ServicesManager}
 * under {@code UniversalAdmin.class}.
 *
 * <p>Only available while UniversalAdmin is enabled. A plugin that declares
 * {@code depend: [UniversalAdmin]} is enabled after it, so {@link #get()} is
 * safe from that plugin's {@code onEnable} - unless UniversalAdmin itself
 * failed to start, which {@link #find()} lets a plugin handle gracefully.
 */
public final class UniversalAdminProvider {

    /**
     * The extension API version: from 2.0 on that of UniversalAdmin itself,
     * without the last number. Do not compare it in an extension - the Java
     * compiler copies the constant into your classes, so you would see the
     * version you compiled against. Ask {@link #supports}.
     */
    public static final String API_VERSION = "2.2";

    private static volatile UniversalAdmin instance;

    private UniversalAdminProvider() {
    }

    /**
     * @throws IllegalStateException if UniversalAdmin is not (or no longer) enabled
     */
    public static UniversalAdmin get() {
        UniversalAdmin current = instance;
        if (current == null) {
            throw new IllegalStateException("UniversalAdmin is not enabled. Make sure it is installed, started without "
                    + "errors, and that your plugin.yml declares depend: [UniversalAdmin].");
        }
        return current;
    }

    public static Optional<UniversalAdmin> find() {
        return Optional.ofNullable(instance);
    }

    public static boolean isAvailable() {
        return instance != null;
    }

    /**
     * Whether the UniversalAdmin that is running has the API of
     * {@code version} ({@code "2.1"}) or newer - to ask before using
     * something added in it. Exists since 2.0: an extension that also runs
     * on older versions catches the {@link NoSuchMethodError}, which means
     * "older than 2.0".
     *
     * @throws IllegalArgumentException if {@code version} is not of the form {@code "2.1"}
     */
    public static boolean supports(String version) {
        String[] running = API_VERSION.split("\\.");
        String[] wanted = version.split("\\.");
        if (wanted.length != 2) {
            throw new IllegalArgumentException("Not an API version like \"2.1\": '" + version + "'");
        }
        int major = Integer.compare(Integer.parseInt(running[0]), Integer.parseInt(wanted[0]));
        return major != 0 ? major > 0 : Integer.parseInt(running[1]) >= Integer.parseInt(wanted[1]);
    }

    /**
     * Internal: set once by UniversalAdmin's own bootstrap. Not for
     * extensions - a second registration is refused.
     */
    public static synchronized void register(UniversalAdmin platform) {
        if (instance != null && instance != platform) {
            throw new IllegalStateException("UniversalAdmin is already registered");
        }
        instance = platform;
    }

    /** Internal: cleared by UniversalAdmin's own bootstrap on disable. */
    public static synchronized void unregister(UniversalAdmin platform) {
        if (instance == platform) {
            instance = null;
        }
    }
}
