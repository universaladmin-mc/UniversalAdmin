package dev.universaladmin.doctor;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.doctor.DoctorBootstrap.SwitchedOff;
import dev.universaladmin.health.HealthResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleDescriptor;
import dev.universaladmin.module.ModuleFailure;
import dev.universaladmin.module.ModuleId;
import dev.universaladmin.module.ModuleRegistry;
import dev.universaladmin.module.ModuleState;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Modules, those of extensions included, that did not start, and why - one line each.
 *
 * @param switchedOff the modules that are not there because {@code config.yml} says so
 */
record ModuleCheck(ModuleRegistry modules, Supplier<Map<ModuleId, ModuleFailure>> failures, Supplier<List<SwitchedOff>> switchedOff)
        implements DoctorCheck.Body {

    @Override
    public List<HealthResult> run() {
        Map<ModuleId, ModuleFailure> reasons = failures.get();
        List<HealthResult> failed = modules.withState(ModuleState.FAILED).stream()
                .map(module -> failed(module, reasons.get(module.descriptor().id())))
                .toList();
        return failed.isEmpty()
                ? List.of(HealthResult.ok("doctor.modules.ok", modules.withState(ModuleState.ENABLED).size()))
                : failed;
    }

    private HealthResult failed(Module module, ModuleFailure failure) {
        Words.Name name = name(module.descriptor());
        if (failure == null) {
            return HealthResult.fail("doctor.modules.unknown", name);
        }
        return switch (failure.reason()) {
            case DEPENDENCY -> dependency(name, failure.missing().stream().sorted(Comparator.comparing(ModuleId::toString)).toList());
            case TABLES -> HealthResult.fail("doctor.modules.tables", name, ErrorText.of(failure.error()));
            case ERROR -> error(name, failure.error());
        };
    }

    /** What is switched off first: that is the one line that says what to type where. */
    private HealthResult dependency(Words.Name name, List<ModuleId> missing) {
        List<SwitchedOff> off = switchedOff.get().stream().filter(module -> missing.contains(module.descriptor().id())).toList();
        if (!off.isEmpty()) {
            return HealthResult.fail("doctor.modules.needs-switched-off", name,
                    new Words.Many(off.stream().map(module -> name(module.descriptor())).toList()),
                    off.stream().map(module -> module.setting() + ": true").collect(Collectors.joining(", ")));
        }
        List<Words.Name> failed = missing.stream().map(modules::get).flatMap(Optional::stream).map(module -> name(module.descriptor())).toList();
        return failed.isEmpty()
                ? HealthResult.fail("doctor.modules.needs-unknown", name,
                        missing.stream().map(ModuleId::toString).collect(Collectors.joining(", ")))
                : HealthResult.fail("doctor.modules.needs-failed", name, new Words.Many(failed));
    }

    private static HealthResult error(Words.Name name, Throwable error) {
        Optional<LinkageError> notFound = ErrorText.notFound(error);
        if (notFound.isEmpty()) {
            return HealthResult.fail("doctor.modules.error", name, ErrorText.of(error));
        }
        return ErrorText.foreignClass(notFound.get())
                .map(missing -> HealthResult.fail("doctor.modules.needs-plugin", name, missing))
                .orElseGet(() -> HealthResult.fail("doctor.modules.other-version", name));
    }

    /** As the main menu calls it. */
    private static Words.Name name(ModuleDescriptor descriptor) {
        Key id = descriptor.id().key();
        return new Words.Name(MessageKey.of("menu." + id.namespace() + "." + id.name() + ".name"), descriptor.displayName());
    }
}
