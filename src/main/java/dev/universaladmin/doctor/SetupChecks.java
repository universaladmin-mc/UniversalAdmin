package dev.universaladmin.doctor;

import dev.universaladmin.doctor.ServerFacts.PluginFact;
import dev.universaladmin.health.HealthResult;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The checks that are one look at how the server is set up. */
final class SetupChecks {

    private static final List<String> PERMISSION_PLUGINS = List.of("LuckPerms", "UltraPermissions", "PowerRanks", "GroupManager",
            "PermissionsEx", "bPermissions", "zPermissions", "PermissionsPlus", "Privileges");

    private SetupChecks() {
    }

    /** Without the account check of the server or of a proxy anybody can join under the name of an operator. */
    static List<HealthResult> login(ServerFacts facts, boolean behindProxy) {
        if (facts.onlineMode()) {
            return List.of(HealthResult.ok("doctor.login.ok"));
        }
        return List.of(behindProxy ? HealthResult.ok("doctor.login.ok-proxy") : HealthResult.fail("doctor.login.offline"));
    }

    /** @param waiting the downloaded version per plugin */
    static List<HealthResult> update(Map<String, String> waiting) {
        if (waiting.isEmpty()) {
            return List.of(HealthResult.ok("doctor.update.ok"));
        }
        return List.of(HealthResult.warn("doctor.update.restart", waiting.entrySet().stream()
                .map(update -> update.getKey() + " " + update.getValue()).sorted().collect(Collectors.joining(", "))));
    }

    static List<HealthResult> audit(boolean enabled) {
        return List.of(enabled ? HealthResult.ok("doctor.audit.ok") : HealthResult.warn("doctor.audit.off"));
    }

    /** Only a hint, and only for a team: who runs a server alone needs no ranks. */
    static List<HealthResult> permissions(ServerFacts facts) {
        List<String> running = facts.plugins().stream().filter(PluginFact::running).map(PluginFact::name)
                .filter(PERMISSION_PLUGINS::contains).toList();
        if (!running.isEmpty()) {
            return List.of(HealthResult.ok("doctor.permissions.ok", running.getFirst(), facts.operators()));
        }
        return List.of(facts.operators() > 1
                ? HealthResult.warn("doctor.permissions.only-operators", facts.operators())
                : HealthResult.ok("doctor.permissions.not-needed", facts.operators()));
    }
}
