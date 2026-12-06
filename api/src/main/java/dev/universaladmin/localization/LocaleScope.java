package dev.universaladmin.localization;

import java.util.function.Supplier;

/**
 * The language texts are looked up in on this thread: a player's own while
 * UniversalAdmin works for them - their menu, their command, a message meant
 * for them - otherwise none, which means the server's language
 * ({@code general.language}). {@link MessageService#get(MessageKey, Object...)}
 * reads it, so code that builds texts needs no change to speak each player's
 * language.
 *
 * <p>The menu and command frameworks set it for the viewer or sender, and the
 * {@link dev.universaladmin.scheduler.TaskScheduler} hands it on to work it
 * runs later for the same player. Set it yourself with {@link #run} or
 * {@link #call} when you build a text for one player outside those - with the
 * language {@link MessageService#localeOf} gives for them.
 *
 * @since 1.9
 */
public final class LocaleScope {

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private LocaleScope() {
    }

    /** The language of this thread's scope, e.g. {@code de_DE}, or {@code null} for the server's. */
    public static String current() {
        return CURRENT.get();
    }

    /** Runs {@code task} with texts in {@code locale} - {@code null} is the server's language. */
    public static void run(String locale, Runnable task) {
        String previous = CURRENT.get();
        set(locale);
        try {
            task.run();
        } finally {
            set(previous);
        }
    }

    /** Like {@link #run}, with a result. */
    public static <T> T call(String locale, Supplier<T> task) {
        String previous = CURRENT.get();
        set(locale);
        try {
            return task.get();
        } finally {
            set(previous);
        }
    }

    /** {@code task} bound to the language of the scope it is created in - to run later, on another thread. */
    public static Runnable wrap(Runnable task) {
        String captured = CURRENT.get();
        return () -> run(captured, task);
    }

    private static void set(String locale) {
        if (locale == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(locale);
        }
    }
}
