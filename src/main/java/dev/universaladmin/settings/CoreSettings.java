package dev.universaladmin.settings;

import dev.universaladmin.login.UncheckedLogin;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.DatabaseType;
import java.time.Duration;
import java.util.List;

/**
 * Every setting owned by the core platform itself (namespace {@code core}) -
 * everything under {@code general}, {@code database}, {@code gui}, {@code audit},
 * {@code modules}, {@code performance}, {@code maintenance}, {@code telemetry},
 * and {@code web} in {@code config.yml}. See docs/user/configuration.md for the full,
 * documented default file and docs/development/settings.md for how a module
 * registers its own settings under its own namespace instead.
 */
public final class CoreSettings {

    private CoreSettings() {
    }

    public static final SettingKey<String> LANGUAGE = SettingKey.of("core", "general.language");
    public static final SettingKey<Boolean> PER_PLAYER_LANGUAGE = SettingKey.of("core", "general.per-player-language");

    public static final SettingKey<DatabaseType> DATABASE_TYPE = SettingKey.of("core", "database.type");
    public static final SettingKey<String> DATABASE_FILE = SettingKey.of("core", "database.file");
    public static final SettingKey<String> DATABASE_HOST = SettingKey.of("core", "database.host");
    public static final SettingKey<Integer> DATABASE_PORT = SettingKey.of("core", "database.port");
    public static final SettingKey<String> DATABASE_NAME = SettingKey.of("core", "database.database");
    public static final SettingKey<String> DATABASE_USERNAME = SettingKey.of("core", "database.username");
    public static final SettingKey<String> DATABASE_PASSWORD = SettingKey.of("core", "database.password");
    public static final SettingKey<Boolean> DATABASE_SSL = SettingKey.of("core", "database.ssl");
    /** Applied by {@code storage.jdbc.MySqlLogin}. */
    public static final SettingKey<Boolean> DATABASE_TRUST_SERVER_KEY = SettingKey.of("core", "database.trust-server-key");
    public static final SettingKey<Integer> DATABASE_POOL_SIZE = SettingKey.of("core", "database.pool-size");
    /** Applied by {@code login.LoginGuard} - see ADR 0033. */
    public static final SettingKey<UncheckedLogin> DATABASE_WHEN_LOGIN_CHECK_FAILS =
            SettingKey.of("core", "database.when-login-check-fails");

    public static final SettingKey<Boolean> GUI_CONFIRMATIONS = SettingKey.of("core", "gui.confirmations");
    public static final SettingKey<Boolean> GUI_STATUS_LINE = SettingKey.of("core", "gui.status-line");

    public static final SettingKey<Boolean> AUDIT_ENABLED = SettingKey.of("core", "audit.enabled");
    public static final SettingKey<Boolean> AUDIT_STAFF_COMMANDS = SettingKey.of("core", "audit.staff-commands");
    public static final SettingKey<Integer> AUDIT_RETENTION_DAYS = SettingKey.of("core", "audit.retention-days");

    public static final SettingKey<Boolean> MODULE_PLAYERS_ENABLED = SettingKey.of("core", "modules.players");
    public static final SettingKey<Boolean> MODULE_MODERATION_ENABLED = SettingKey.of("core", "modules.moderation");
    public static final SettingKey<Boolean> MODULE_SERVER_ENABLED = SettingKey.of("core", "modules.server");
    public static final SettingKey<Boolean> MODULE_WORLDS_ENABLED = SettingKey.of("core", "modules.worlds");
    public static final SettingKey<Boolean> MODULE_WHITELIST_ENABLED = SettingKey.of("core", "modules.whitelist");
    public static final SettingKey<Boolean> MODULE_PERFORMANCE_ENABLED = SettingKey.of("core", "modules.performance");
    public static final SettingKey<Boolean> MODULE_AUDIT_ENABLED = SettingKey.of("core", "modules.audit");
    public static final SettingKey<Boolean> MODULE_SETTINGS_ENABLED = SettingKey.of("core", "modules.settings");
    public static final SettingKey<Boolean> MODULE_REPORTS_ENABLED = SettingKey.of("core", "modules.reports");
    public static final SettingKey<Boolean> MODULE_CHAT_ENABLED = SettingKey.of("core", "modules.chat");
    public static final SettingKey<Boolean> MODULE_NICK_ENABLED = SettingKey.of("core", "modules.nick");
    public static final SettingKey<Boolean> MODULE_BACKUPS_ENABLED = SettingKey.of("core", "modules.backups");
    public static final SettingKey<Boolean> MODULE_SCHEDULE_ENABLED = SettingKey.of("core", "modules.schedule");

    public static final SettingKey<Duration> PERFORMANCE_REFRESH_INTERVAL =
            SettingKey.of("core", "performance.refresh-interval");

    public static final SettingKey<Boolean> MAINTENANCE_ENABLED = SettingKey.of("core", "maintenance.enabled");
    public static final SettingKey<String> MAINTENANCE_KICK_MESSAGE = SettingKey.of("core", "maintenance.kick-message");
    /**
     * What {@link #MAINTENANCE_KICK_MESSAGE} was until 2.4, in the config.yml of
     * every updated server: English everywhere. It counts as not set.
     */
    public static final String MAINTENANCE_KICK_MESSAGE_AS_SHIPPED = "<red>Server is currently under maintenance.";
    public static final SettingKey<Boolean> MAINTENANCE_SERVER_LIST = SettingKey.of("core", "maintenance.show-in-server-list");

    public static final SettingKey<Boolean> TELEMETRY_ENABLED = SettingKey.of("core", "telemetry.enabled");
    public static final SettingKey<Duration> TELEMETRY_INTERVAL = SettingKey.of("core", "telemetry.interval");

    /** The one switch {@code /admin update} and the background checker both respect - see {@code update.UpdateCheckService}. */
    public static final SettingKey<Boolean> UPDATE_CHECK_ENABLED = SettingKey.of("core", "update.check-for-updates");
    public static final SettingKey<Duration> UPDATE_CHECK_INTERVAL = SettingKey.of("core", "update.check-interval");
    /** Download newer releases on their own (except breaking major versions) - see {@code update.UpdateCheckService}. */
    public static final SettingKey<Boolean> UPDATE_AUTO_DOWNLOAD = SettingKey.of("core", "update.auto-download");
    /** Read from the file by {@code storage.backup.DataBackup}, before the settings are loaded. */
    public static final SettingKey<Integer> UPDATE_BACKUPS = SettingKey.of("core", "update.backups");

    public static final SettingKey<Boolean> WEB_ENABLED = SettingKey.of("core", "web.enabled");

    public static final SettingKey<Boolean> COMMAND_SHORTCUTS_ENABLED = SettingKey.of("core", "commands.shortcuts.enabled");
    public static final SettingKey<List<String>> COMMAND_SHORTCUTS_DISABLED = SettingKey.of("core", "commands.shortcuts.disabled");

    /** Network mode - see {@code network.DefaultNetworkService} and docs/user/network.md. */
    public static final SettingKey<Boolean> NETWORK_ENABLED = SettingKey.of("core", "network.enabled");
    public static final SettingKey<String> NETWORK_SERVER_NAME = SettingKey.of("core", "network.server-name");
    public static final SettingKey<Duration> NETWORK_POLL_INTERVAL = SettingKey.of("core", "network.poll-interval");
    public static final SettingKey<Boolean> NETWORK_PROXY_SERVER_LIST = SettingKey.of("core", "network.list-other-servers");

    public static void registerAll(SettingRegistry registry) {
        registry.register(SettingDefinition.builder(LANGUAGE, SettingTypes.STRING, "en_US")
                .description("Active locale; any key missing there falls back to en_US, then to a visible marker.")
                .validator(SettingValidators.matches("[a-z]{2}_[A-Z]{2}", "a locale code like en_US or de_DE"))
                .build());
        registry.register(SettingDefinition.builder(PER_PLAYER_LANGUAGE, SettingTypes.BOOLEAN, true)
                .description("Speak to each player in the language of their game, if UniversalAdmin has texts in it; otherwise general.language.")
                .build());

        registerDatabaseSettings(registry);

        registry.register(SettingDefinition.builder(GUI_CONFIRMATIONS, SettingTypes.BOOLEAN, true)
                .description("Ask for confirmation before destructive GUI actions.")
                .build());
        registry.register(SettingDefinition.builder(GUI_STATUS_LINE, SettingTypes.BOOLEAN, true)
                .description("Show staff what they have switched on (vanish, staff mode, godmode, nick, ...) in the action bar.")
                .build());

        registry.register(SettingDefinition.builder(AUDIT_ENABLED, SettingTypes.BOOLEAN, true)
                .description("Whether AuditService actually records events.")
                .build());
        registry.register(SettingDefinition.builder(AUDIT_STAFF_COMMANDS, SettingTypes.BOOLEAN, true)
                .description("Also record commands like /op, /give, /gamemode, /lp and /stop when staff types them.")
                .build());
        registry.register(SettingDefinition.builder(AUDIT_RETENTION_DAYS, SettingTypes.INTEGER, 0)
                .description("How many days of audit history to keep; 0 = unlimited (never deleted).")
                .validator(SettingValidators.intRange(0, 3650))
                .build());

        registerModuleToggle(registry, MODULE_PLAYERS_ENABLED, "Players");
        registerModuleToggle(registry, MODULE_MODERATION_ENABLED, "Moderation");
        registerModuleToggle(registry, MODULE_SERVER_ENABLED, "Server");
        registerModuleToggle(registry, MODULE_WORLDS_ENABLED, "Worlds");
        registerModuleToggle(registry, MODULE_WHITELIST_ENABLED, "Whitelist");
        registerModuleToggle(registry, MODULE_PERFORMANCE_ENABLED, "Performance");
        registerModuleToggle(registry, MODULE_AUDIT_ENABLED, "Audit Log");
        registerModuleToggle(registry, MODULE_SETTINGS_ENABLED, "Settings");
        registerModuleToggle(registry, MODULE_REPORTS_ENABLED, "Reports");
        registerModuleToggle(registry, MODULE_CHAT_ENABLED, "Chat");
        registerModuleToggle(registry, MODULE_NICK_ENABLED, "Nick");
        registerModuleToggle(registry, MODULE_BACKUPS_ENABLED, "Inventory backups");
        registerModuleToggle(registry, MODULE_SCHEDULE_ENABLED, "Schedule");

        registry.register(SettingDefinition.builder(PERFORMANCE_REFRESH_INTERVAL, SettingTypes.DURATION, Duration.ofSeconds(5))
                .description("How often the Performance module refreshes its TPS/MSPT snapshot.")
                .validator(SettingValidators.durationRange(Duration.ofSeconds(1), Duration.ofMinutes(10)))
                .requiresRestart(true)
                .build());

        registry.register(SettingDefinition.builder(MAINTENANCE_ENABLED, SettingTypes.BOOLEAN, false)
                .description("Reject new joins with maintenance-kick-message while true.")
                .build());
        registry.register(SettingDefinition.builder(
                        MAINTENANCE_KICK_MESSAGE, SettingTypes.STRING, "")
                .description("What players read who cannot join during maintenance (MiniMessage). Empty: the text of the language file.")
                .build());
        registry.register(SettingDefinition.builder(MAINTENANCE_SERVER_LIST, SettingTypes.BOOLEAN, true)
                .description("Show this server's maintenance in the server list; behind a proxy the proxy answers it.")
                .build());

        registerTelemetrySettings(registry);
        registerUpdateCheckSettings(registry);

        registry.register(SettingDefinition.builder(WEB_ENABLED, SettingTypes.BOOLEAN, false)
                .description("Reserved for the future web app (see docs/architecture/web-future.md); has no effect yet.")
                .build());

        registry.register(SettingDefinition.builder(COMMAND_SHORTCUTS_ENABLED, SettingTypes.BOOLEAN, true)
                .description("Register short top-level commands such as /kick or /vanish next to /admin kick; /universaladmin:kick always works.")
                .requiresRestart(true)
                .build());
        registry.register(SettingDefinition.builder(COMMAND_SHORTCUTS_DISABLED, SettingTypes.STRING_LIST, List.of())
                .description("Shortcut labels to skip (e.g. [ban, mute]) - for clashes with another plugin you want to keep.")
                .requiresRestart(true)
                .build());

        registerNetworkSettings(registry);
    }

    /** Network mode: every server of a proxy network shares the MySQL/MariaDB database - see docs/user/network.md. */
    private static void registerNetworkSettings(SettingRegistry registry) {
        registry.register(SettingDefinition.builder(NETWORK_ENABLED, SettingTypes.BOOLEAN, false)
                .description("Connect this server with the other servers of your proxy network (Velocity/BungeeCord). "
                        + "Needs database.type: mysql, shared by all servers.")
                .requiresRestart(true)
                .build());
        registry.register(SettingDefinition.builder(NETWORK_SERVER_NAME, SettingTypes.STRING, "")
                .description("This server's name exactly as in the proxy config (e.g. lobby). Empty: ask the proxy when the first player joins.")
                .validator(SettingValidators.matches("[A-Za-z0-9_.\\-]{0,64}", "letters, digits, '.', '_' or '-' (at most 64)"))
                .requiresRestart(true)
                .build());
        registry.register(SettingDefinition.builder(NETWORK_POLL_INTERVAL, SettingTypes.DURATION, Duration.ofSeconds(1))
                .description("How often messages from the other servers (staff chat, bans, reports) are fetched.")
                .validator(SettingValidators.durationRange(Duration.ofMillis(250), Duration.ofSeconds(10)))
                .requiresRestart(true)
                .build());
        registry.register(SettingDefinition.builder(NETWORK_PROXY_SERVER_LIST, SettingTypes.BOOLEAN, true)
                .description("Also list servers without UniversalAdmin (and their players), asked from the proxy.")
                .build());
    }

    /**
     * Anonymous usage statistics - see docs/user/telemetry.md for exactly what
     * a heartbeat contains and what it never contains. The endpoint itself is
     * not a setting: it is fixed to the official nicki41-telemetry instance
     * in {@code TelemetryBootstrap}, so this is the only on/off switch.
     *
     * <p>{@code telemetry.enabled} deliberately does <b>not</b> require a
     * restart: it is read again on every heartbeat, so turning statistics off
     * and running {@code /admin reload} stops them immediately. The interval
     * shapes a long-lived object (a timer) built once at startup, so that one
     * does require a restart.
     */
    private static void registerTelemetrySettings(SettingRegistry registry) {
        registry.register(SettingDefinition.builder(TELEMETRY_ENABLED, SettingTypes.BOOLEAN, true)
                .description("Send anonymous usage statistics (see docs/user/telemetry.md); false sends nothing at all.")
                .build());
        registry.register(SettingDefinition.builder(TELEMETRY_INTERVAL, SettingTypes.DURATION, Duration.ofMinutes(30))
                .description("Time between heartbeats; a random extra of up to half this value is added to each one.")
                .validator(SettingValidators.durationRange(Duration.ofMinutes(5), Duration.ofHours(24)))
                .requiresRestart(true)
                .build());
    }

    /**
     * {@code UPDATE_CHECK_ENABLED} is live: read on every tick of a timer
     * that always runs, see {@code update.UpdateCheckBootstrap}
     * ({@code /admin update} works either way).
     * {@code UPDATE_CHECK_INTERVAL} changes the timer itself, so that one
     * does require a restart, same reasoning as {@code TELEMETRY_INTERVAL}.
     */
    private static void registerUpdateCheckSettings(SettingRegistry registry) {
        registry.register(SettingDefinition.builder(UPDATE_CHECK_ENABLED, SettingTypes.BOOLEAN, true)
                .description("Check GitHub for a newer UniversalAdmin release and notify staff/console; false checks nothing automatically ('/admin update' still works on demand).")
                .build());
        registry.register(SettingDefinition.builder(UPDATE_CHECK_INTERVAL, SettingTypes.DURATION, Duration.ofHours(6))
                .description("Time between automatic update checks; a random extra of up to half this value is added to each one.")
                .validator(SettingValidators.durationRange(Duration.ofHours(1), Duration.ofDays(7)))
                .requiresRestart(true)
                .build());
        registry.register(SettingDefinition.builder(UPDATE_AUTO_DOWNLOAD, SettingTypes.BOOLEAN, true)
                .description("Download a newer release of UniversalAdmin and its extensions into plugins/update/ on its own; "
                        + "it is applied at the next restart. A major version with breaking changes waits for /admin update.")
                .build());
        registry.register(SettingDefinition.builder(UPDATE_BACKUPS, SettingTypes.INTEGER, 5)
                .description("Before the first start of another version the settings and the SQLite database are copied into backups/; "
                        + "this many of these copies are kept, 0 makes none.")
                .validator(SettingValidators.intRange(0, 100))
                .build());
    }

    private static void registerDatabaseSettings(SettingRegistry registry) {
        registry.register(SettingDefinition.builder(DATABASE_TYPE, SettingTypes.enumOf(DatabaseType.class), DatabaseType.SQLITE)
                .description("sqlite (default) or mysql (the driver also speaks MariaDB's protocol).")
                .requiresRestart(true)
                .build());
        registry.register(SettingDefinition.builder(DATABASE_FILE, SettingTypes.STRING, "data.db")
                .description("SQLite database file name, relative to the plugin data folder.")
                .requiresRestart(true)
                .build());
        registry.register(SettingDefinition.builder(DATABASE_HOST, SettingTypes.STRING, "localhost")
                .requiresRestart(true)
                .build());
        registry.register(SettingDefinition.builder(DATABASE_PORT, SettingTypes.INTEGER, 3306)
                .validator(SettingValidators.intRange(1, 65535))
                .requiresRestart(true)
                .build());
        registry.register(SettingDefinition.builder(DATABASE_NAME, SettingTypes.STRING, "universaladmin")
                .requiresRestart(true)
                .build());
        registry.register(SettingDefinition.builder(DATABASE_USERNAME, SettingTypes.STRING, "universaladmin")
                .requiresRestart(true)
                .build());
        registry.register(SettingDefinition.builder(DATABASE_PASSWORD, SettingTypes.STRING, "")
                .requiresRestart(true)
                .sensitive(true)
                .build());
        registry.register(SettingDefinition.builder(DATABASE_SSL, SettingTypes.BOOLEAN, true)
                .requiresRestart(true)
                .build());
        registry.register(SettingDefinition.builder(DATABASE_TRUST_SERVER_KEY, SettingTypes.BOOLEAN, false)
                .description("Without SSL: log in to a MySQL 8 database on another machine with a key nobody vouches for. "
                        + "Whoever is on the network in between could read the password.")
                .requiresRestart(true)
                .build());
        registry.register(SettingDefinition.builder(DATABASE_POOL_SIZE, SettingTypes.INTEGER, 10)
                .validator(SettingValidators.intRange(1, 100))
                .requiresRestart(true)
                .build());
        registry.register(SettingDefinition.builder(
                        DATABASE_WHEN_LOGIN_CHECK_FAILS, SettingTypes.enumOf(UncheckedLogin.class), UncheckedLogin.REFUSE)
                .description("While the database does not answer, nobody can tell who is banned: refuse the login (try again in a moment) or allow it.")
                .build());
    }

    private static void registerModuleToggle(SettingRegistry registry, SettingKey<Boolean> key, String moduleDisplayName) {
        registry.register(SettingDefinition.builder(key, SettingTypes.BOOLEAN, true)
                .description("Enable/disable the " + moduleDisplayName + " module.")
                .requiresRestart(true)
                .build());
    }

    /** Assembles a {@link DatabaseConfig} from the individually-registered {@code database.*} settings. */
    public static DatabaseConfig readDatabaseConfig(SettingsService settings) {
        return new DatabaseConfig(
                settings.get(DATABASE_TYPE),
                settings.get(DATABASE_FILE),
                settings.get(DATABASE_HOST),
                settings.get(DATABASE_PORT),
                settings.get(DATABASE_NAME),
                settings.get(DATABASE_USERNAME),
                settings.get(DATABASE_PASSWORD),
                settings.get(DATABASE_SSL),
                settings.get(DATABASE_TRUST_SERVER_KEY),
                settings.get(DATABASE_POOL_SIZE));
    }
}
