package dev.universaladmin.health;

import dev.universaladmin.localization.MessageKey;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * What a {@link HealthCheck} found: one line of {@code /admin doctor}.
 *
 * <p>The text is one from the language files. For {@link HealthStatus#WARN}
 * and {@link HealthStatus#FAIL} it says what is wrong <em>and</em> what to
 * do about it; for {@link HealthStatus#OK} a few words are enough.
 *
 * <p>Arguments fill {@code {0}}, {@code {1}}, ... A {@link MessageKey} is
 * translated, everything else is shown as it is and may contain anything.
 * Never put a password or a token into one.
 *
 * <p>People attach the report file to public issues. Of an extension's
 * arguments only translated texts are in it, everything else is left out:
 * a number can be the id of an account just as well. What anybody may read
 * says so with {@link #harmless}:
 *
 * <pre>{@code
 * HealthResult.warn("mybot.doctor.queue", bot.channelName(), HealthResult.harmless(bot.queued()))
 * }</pre>
 *
 * @since 2.5
 */
public final class HealthResult {

    private final HealthStatus status;
    private final MessageKey message;
    private final List<Object> arguments;

    private HealthResult(HealthStatus status, String messageKey, Object[] arguments) {
        this.status = status;
        this.message = MessageKey.of(Objects.requireNonNull(messageKey, "messageKey"));
        this.arguments = Collections.unmodifiableList(new ArrayList<>(Arrays.asList(arguments)));
    }

    /** All is well. */
    public static HealthResult ok(String messageKey, Object... arguments) {
        return new HealthResult(HealthStatus.OK, messageKey, arguments);
    }

    /** It works, but the server owner should know about it. */
    public static HealthResult warn(String messageKey, Object... arguments) {
        return new HealthResult(HealthStatus.WARN, messageKey, arguments);
    }

    /** Something does not work. */
    public static HealthResult fail(String messageKey, Object... arguments) {
        return new HealthResult(HealthStatus.FAIL, messageKey, arguments);
    }

    /**
     * An argument that may be in the report file, which people post in
     * public: a version, a count. Not for anything somebody typed or that
     * says where something is - names, ids, addresses, messages of exceptions.
     */
    public static Object harmless(Object value) {
        return new Harmless(value);
    }

    public HealthStatus status() {
        return status;
    }

    /** The text. */
    public MessageKey message() {
        return message;
    }

    /** What to put into the text; one from {@link #harmless} is a {@link Harmless}. */
    public List<Object> arguments() {
        return arguments;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof HealthResult result && status == result.status && message.equals(result.message)
                && arguments.equals(result.arguments);
    }

    @Override
    public int hashCode() {
        return Objects.hash(status, message, arguments);
    }

    @Override
    public String toString() {
        return status + " " + message + " " + arguments;
    }

    /** An argument that may be in the report file, see {@link HealthResult#harmless}. */
    public static final class Harmless {

        private final Object value;

        private Harmless(Object value) {
            this.value = value;
        }

        public Object value() {
            return value;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Harmless harmless && Objects.equals(value, harmless.value);
        }

        @Override
        public int hashCode() {
            return Objects.hashCode(value);
        }

        @Override
        public String toString() {
            return String.valueOf(value);
        }
    }
}
