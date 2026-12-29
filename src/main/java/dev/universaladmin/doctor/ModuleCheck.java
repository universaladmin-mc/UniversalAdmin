package dev.universaladmin.doctor;

import dev.universaladmin.health.HealthResult;
import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleFailure;
import dev.universaladmin.module.ModuleId;
import dev.universaladmin.module.ModuleRegistry;
import dev.universaladmin.module.ModuleState;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** Modules, those of extensions included, that did not start, and why - one line each. */
record ModuleCheck(ModuleRegistry modules, Supplier<Map<ModuleId, ModuleFailure>> failures) implements DoctorCheck.Body {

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
        String name = module.descriptor().displayName();
        if (failure == null) {
            return HealthResult.fail("doctor.modules.unknown", name);
        }
        return switch (failure.reason()) {
            case DEPENDENCY -> HealthResult.fail("doctor.modules.dependency", name,
                    failure.missing().stream().map(this::nameOf).sorted().collect(Collectors.joining(", ")));
            case TABLES -> HealthResult.fail("doctor.modules.tables", name, ErrorText.of(failure.error()));
            case ERROR -> ErrorText.otherVersion(failure.error()).isPresent()
                    ? HealthResult.fail("doctor.modules.other-version", name)
                    : HealthResult.fail("doctor.modules.error", name, ErrorText.of(failure.error()));
        };
    }

    private String nameOf(ModuleId id) {
        return modules.get(id).map(module -> module.descriptor().displayName()).orElse(id.toString());
    }
}
