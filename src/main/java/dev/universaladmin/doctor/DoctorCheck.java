package dev.universaladmin.doctor;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.health.HealthCheckRegistry;
import dev.universaladmin.health.HealthResult;
import dev.universaladmin.localization.MessageKey;
import java.util.List;

/**
 * One thing the doctor looks at. Unlike the {@code HealthCheck} of the API a
 * built-in one can give several lines - one per module that did not start -
 * or none at all, if it is not about this server.
 *
 * @param unanswered the line if it takes too long; {@code null} for the usual one
 */
public record DoctorCheck(Key id, MessageKey name, Body body, HealthResult unanswered) {

    /** Looks and answers, off the main thread. May wait and may throw, see {@link DoctorService}. */
    @FunctionalInterface
    public interface Body {
        List<HealthResult> run() throws Exception;
    }

    /** A check of the core; its name is the text {@code doctor.name.<id>}. */
    static DoctorCheck core(String id, Body body) {
        return core(id, body, null);
    }

    static DoctorCheck core(String id, Body body, HealthResult unanswered) {
        return new DoctorCheck(Key.core(id), MessageKey.of("doctor.name." + id), body, unanswered);
    }

    static DoctorCheck of(HealthCheckRegistry.Entry entry) {
        return new DoctorCheck(entry.id(), entry.name(), new Registered(entry), null);
    }

    /** Whether it is UniversalAdmin's own, whatever a registered one calls itself. */
    boolean builtIn() {
        return !(body instanceof Registered);
    }

    /** A record, so that the same registration is equal to itself in the next run. */
    private record Registered(HealthCheckRegistry.Entry entry) implements Body {

        @Override
        public List<HealthResult> run() throws Exception {
            HealthResult result = entry.check().run();
            return result == null ? List.of() : List.of(result);
        }
    }
}
