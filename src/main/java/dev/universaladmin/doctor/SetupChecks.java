package dev.universaladmin.doctor;

import dev.universaladmin.health.HealthResult;
import dev.universaladmin.network.ProxySetup;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/** The checks that are one look at how the server is set up. */
final class SetupChecks {

    private static final List<String> PERMISSION_PLUGINS = List.of("LuckPerms", "UltraPermissions", "PowerRanks", "GroupManager",
            "PermissionsEx", "bPermissions", "zPermissions", "PermissionsPlus", "Privileges");
    /** Plugins that ask players of an offline-mode server for a password. */
    private static final List<String> LOGIN_PLUGINS = List.of("AuthMe", "nLogin", "LoginSecurity", "OpeNLogin", "LibreLogin",
            "UserLogin", "xAuth", "CrazyLogin");
    /** Lets nobody in who does not bring the token of the proxy. */
    private static final List<String> BUNGEE_GUARD = List.of("BungeeGuard");
    /** From here on it is a team, and somebody in it does not need to be allowed everything. */
    private static final int MANY_OPERATORS = 5;

    private SetupChecks() {
    }

    /**
     * Whether somebody can join under the name of an operator. Behind a proxy
     * this server can only tell whether players have to come through it, not
     * whether the proxy checks their accounts.
     */
    static List<HealthResult> login(ServerFacts facts, ProxySetup proxy) {
        boolean velocity = proxy.velocity() && proxy.velocitySecret();
        if (facts.onlineMode()) {
            // The server asks for the account before it talks to the proxy, and only the player could answer.
            return List.of(velocity || proxy.bungeeCord()
                    ? HealthResult.fail("doctor.login.proxy-locked-out", proxy.setting().path(), proxy.setting().file())
                    : HealthResult.ok("doctor.login.ok"));
        }
        if (velocity) {
            return List.of(HealthResult.ok("doctor.login.velocity"));
        }
        if (proxy.velocity()) {
            return List.of(HealthResult.fail("doctor.login.no-secret"));
        }
        if (proxy.bungeeCord()) {
            // Before the login plugin: that one asks for the password of a name, and whoever comes past the proxy
            // also brings the UUID, with the operator rights and the permissions that belong to it.
            return List.of(bungeeCord(facts));
        }
        return List.of(facts.running(LOGIN_PLUGINS).map(plugin -> HealthResult.ok("doctor.login.plugin", plugin))
                .orElseGet(() -> HealthResult.fail("doctor.login.offline")));
    }

    /** In this mode the server believes the name and the UUID anybody sends who can reach its port. */
    private static HealthResult bungeeCord(ServerFacts facts) {
        if (facts.running(BUNGEE_GUARD).isPresent()) {
            return HealthResult.ok("doctor.login.bungee-guard");
        }
        return facts.onlyLocal() ? HealthResult.ok("doctor.login.bungee-local") : HealthResult.warn("doctor.login.bungee");
    }

    /**
     * @param waiting   the downloaded version per plugin
     * @param available the newer version per plugin that is not downloaded
     */
    static List<HealthResult> update(Map<String, String> waiting, Map<String, String> available) {
        List<HealthResult> lines = new ArrayList<>();
        if (!waiting.isEmpty()) {
            lines.add(HealthResult.warn("doctor.update.restart", listed(waiting)));
        }
        if (!available.isEmpty()) {
            lines.add(HealthResult.warn("doctor.update.available", listed(available)));
        }
        return lines.isEmpty() ? List.of(HealthResult.ok("doctor.update.ok")) : lines;
    }

    private static String listed(Map<String, String> versions) {
        return versions.entrySet().stream().map(update -> update.getKey() + " " + update.getValue()).sorted()
                .collect(Collectors.joining(", "));
    }

    static List<HealthResult> audit(boolean enabled) {
        return List.of(enabled ? HealthResult.ok("doctor.audit.ok") : HealthResult.warn("doctor.audit.off"));
    }

    /** Only a hint, and only for a bigger team: a few friends who trust each other are no mistake. */
    static List<HealthResult> permissions(ServerFacts facts) {
        Optional<String> plugin = facts.running(PERMISSION_PLUGINS);
        if (plugin.isPresent()) {
            return List.of(HealthResult.ok("doctor.permissions.ok", plugin.get(), facts.operators()));
        }
        return List.of(facts.operators() >= MANY_OPERATORS
                ? HealthResult.warn("doctor.permissions.only-operators", facts.operators())
                : HealthResult.ok("doctor.permissions.not-needed", facts.operators()));
    }
}
