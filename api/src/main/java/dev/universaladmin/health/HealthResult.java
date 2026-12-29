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
 * Never put a password or a token into one. In the report file, which people
 * send to others, only numbers and translated texts of an extension's
 * arguments appear, any other text is left out.
 *
 * @param message   the text
 * @param arguments what to put into it
 * @since 2.5
 */
public record HealthResult(HealthStatus status, MessageKey message, List<Object> arguments) {

    public HealthResult {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(message, "message");
        arguments = Collections.unmodifiableList(new ArrayList<>(arguments));
    }

    public static HealthResult ok(String messageKey, Object... arguments) {
        return new HealthResult(HealthStatus.OK, MessageKey.of(messageKey), Arrays.asList(arguments));
    }

    public static HealthResult warn(String messageKey, Object... arguments) {
        return new HealthResult(HealthStatus.WARN, MessageKey.of(messageKey), Arrays.asList(arguments));
    }

    public static HealthResult fail(String messageKey, Object... arguments) {
        return new HealthResult(HealthStatus.FAIL, MessageKey.of(messageKey), Arrays.asList(arguments));
    }
}
