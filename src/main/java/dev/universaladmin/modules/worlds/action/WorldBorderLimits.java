package dev.universaladmin.modules.worlds.action;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionValidator;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.worlds.WorldFormat;
import java.util.Optional;

/**
 * What Minecraft allows for a world border. Checked before the change so the
 * answer names the limit - the server only throws, or for the damage accepts
 * a number that makes no sense.
 */
public final class WorldBorderLimits {

    /** {@code WorldBorder#getMaxSize()} and {@code getMaxCenterCoordinate()}, the same in every world. */
    static final double MAX_SIZE = 59_999_968;
    static final double MAX_CENTER = 29_999_984;
    /** The server counts the time in ticks, in an int. */
    static final int MAX_SECONDS = Integer.MAX_VALUE / 20;

    private WorldBorderLimits() {
    }

    public static ActionValidator<SetWorldBorderSizeInput> size() {
        return (context, input) -> {
            if (!within(input.size(), 1, MAX_SIZE)) {
                return refuse("worlds.action.border-size-range", "1", WorldFormat.number(MAX_SIZE));
            }
            Long seconds = input.transitionSeconds();
            return seconds == null || seconds >= 0 && seconds <= MAX_SECONDS
                    ? Optional.empty()
                    : refuse("worlds.action.border-time-range", Integer.toString(MAX_SECONDS));
        };
    }

    public static ActionValidator<SetWorldBorderCenterInput> center() {
        return (context, input) -> within(input.x(), -MAX_CENTER, MAX_CENTER) && within(input.z(), -MAX_CENTER, MAX_CENTER)
                ? Optional.empty()
                : refuse("worlds.action.border-center-range", WorldFormat.number(MAX_CENTER));
    }

    public static ActionValidator<SetWorldBorderDamageInput> damage() {
        return (context, input) -> within(input.amount(), 0, Double.MAX_VALUE) && within(input.buffer(), 0, Double.MAX_VALUE)
                ? Optional.empty()
                : refuse("worlds.action.border-damage-range");
    }

    public static ActionValidator<SetWorldBorderWarningInput> warning() {
        return (context, input) -> {
            if (input.distance() < 0) {
                return refuse("worlds.action.border-distance-range");
            }
            return input.timeSeconds() >= 0 && input.timeSeconds() <= MAX_SECONDS
                    ? Optional.empty()
                    : refuse("worlds.action.border-time-range", Integer.toString(MAX_SECONDS));
        };
    }

    /** {@code false} for NaN too. */
    private static boolean within(double value, double min, double max) {
        return value >= min && value <= max;
    }

    private static Optional<ValidationError> refuse(String key, Object... args) {
        return Optional.of(ValidationError.of(ActionResult.FailureReason.VALIDATION, MessageKey.of(key), args));
    }
}
