package dev.universaladmin.module;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.bootstrap.UniversalAdminPlatform;
import dev.universaladmin.command.CommandRegistry;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.extension.ExtensionManager;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.GuiRegistry;
import dev.universaladmin.gui.GuiSessionManager;
import dev.universaladmin.gui.MaterialIconProvider;
import dev.universaladmin.gui.PlayerMenuRegistry;
import dev.universaladmin.gui.StatusToggleRegistry;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.notification.StaffAlerts;
import dev.universaladmin.permission.PermissionRegistry;
import dev.universaladmin.schedule.TaskKindRegistry;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingRegistry;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.Migration;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.StorageService;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Exercises {@link ModuleManager}/{@link ModuleRegistry} without a running
 * Paper server - only {@link Plugin} and the other Bukkit-facing services
 * are mocked, since none of the test modules below actually call into them
 * (they only touch {@link ModuleContext#resources()}'s plain-Closeable path).
 */
class ModuleManagerTest {

    private ModuleManager managerWithRegistry(ModuleRegistry registry) {
        return managerWithRegistry(registry, mock(StorageService.class));
    }

    private ModuleManager managerWithRegistry(ModuleRegistry registry, StorageService storage) {
        UniversalAdmin platform = new UniversalAdminPlatform(
                mock(Plugin.class),
                "0.1.0-TEST",
                Instant.now(),
                Logger.getLogger("ModuleManagerTest"),
                new SettingRegistry(),
                mock(SettingsService.class),
                mock(TaskScheduler.class),
                storage,
                new ServiceRegistry(),
                new ActionRegistry(),
                mock(ActionExecutor.class),
                new GuiRegistry(),
                new GuiFramework(new GuiSessionManager(), new MaterialIconProvider(Logger.getLogger("ModuleManagerTest"))),
                new PlayerMenuRegistry(), new StatusToggleRegistry(), new TaskKindRegistry(),
                new CommandRegistry(),
                mock(ExtensionManager.class),
                new PermissionRegistry(),
                registry,
                mock(AuditService.class),
                mock(MessageService.class),
                mock(NotificationService.class),
                mock(StaffAlerts.class),
                mock(NetworkService.class));
        return new ModuleManager(platform);
    }

    @Test
    void registeringAModuleMarksItDiscovered() {
        ModuleRegistry registry = new ModuleRegistry();
        ModuleManager manager = managerWithRegistry(registry);
        RecordingModule a = new RecordingModule("a");

        manager.register(a);

        assertEquals(ModuleState.DISCOVERED, registry.state(a.descriptor().id()));
        assertTrue(registry.all().contains(a));
    }

    @Test
    void rejectsDuplicateModuleId() {
        ModuleRegistry registry = new ModuleRegistry();
        ModuleManager manager = managerWithRegistry(registry);
        manager.register(new RecordingModule("a"));

        assertThrows(IllegalStateException.class, () -> manager.register(new RecordingModule("a")));
    }

    @Test
    void loadThenEnableRunInOrderAndTransitionState() {
        ModuleRegistry registry = new ModuleRegistry();
        ModuleManager manager = managerWithRegistry(registry);
        RecordingModule a = new RecordingModule("a");
        manager.register(a);

        manager.loadAll();
        assertEquals(ModuleState.LOADED, registry.state(a.descriptor().id()));

        manager.enableAll();
        assertEquals(ModuleState.ENABLED, registry.state(a.descriptor().id()));

        assertEquals(List.of("a:load", "a:enable"), a.calls());
    }

    @Test
    void aFailingModuleIsIsolatedFromOthers() {
        ModuleRegistry registry = new ModuleRegistry();
        ModuleManager manager = managerWithRegistry(registry);
        RecordingModule failing = new RecordingModule("failing").failOnEnable();
        RecordingModule ok = new RecordingModule("ok");
        manager.register(failing);
        manager.register(ok);

        manager.loadAll();
        manager.enableAll();

        assertEquals(ModuleState.FAILED, registry.state(failing.descriptor().id()));
        assertEquals(ModuleState.ENABLED, registry.state(ok.descriptor().id()));
        assertTrue(ok.calls().contains("ok:enable"));
    }

    /** An extension built against another API version fails with an Error, not an Exception. */
    @Test
    void aModuleThatDoesNotFitTheApiIsIsolatedFromOthers() {
        ModuleRegistry registry = new ModuleRegistry();
        ModuleManager manager = managerWithRegistry(registry);
        List<String> events = new ArrayList<>();
        Module onLoad = failingWith("on-load", true, events);
        Module onEnable = failingWith("on-enable", false, events);
        Module late = failingWith("late", true, events);
        RecordingModule ok = new RecordingModule("ok");
        manager.register(onLoad);
        manager.register(onEnable);
        manager.register(ok);

        manager.loadAll();
        manager.enableAll();

        assertEquals(ModuleState.FAILED, registry.state(onLoad.descriptor().id()));
        assertEquals(ModuleState.FAILED, registry.state(onEnable.descriptor().id()));
        assertEquals(ModuleState.ENABLED, registry.state(ok.descriptor().id()));
        assertEquals(ModuleState.FAILED, manager.loadAndEnable(late, () -> { }));
        assertEquals(List.of("on-load released", "on-enable released", "late released"), events);
        for (Module failed : List.of(onLoad, onEnable, late)) {
            ModuleFailure failure = manager.failures().get(failed.descriptor().id());
            assertEquals(ModuleFailure.Reason.ERROR, failure.reason());
            assertTrue(failure.error() instanceof LinkageError);
        }
        assertEquals(3, manager.failures().size());
    }

    /** One module's tables cannot be created: that module stays off, and whoever needs it - not the plugin. */
    @Test
    void aFailingMigrationOnlyFailsTheModuleItBelongsTo(@TempDir Path dir) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("test.db"), dir);
        try {
            StorageService storage = mock(StorageService.class);
            when(storage.migrations()).thenReturn(new MigrationRunner(dataSource, Logger.getLogger("ModuleManagerTest")));
            ModuleRegistry registry = new ModuleRegistry();
            ModuleManager manager = managerWithRegistry(registry, storage);
            RecordingModule backups = new RecordingModule("backups").withMigration("test:backups", true);
            RecordingModule schedule = new RecordingModule("schedule").withMigration("test:schedule", false);
            RecordingModule needsBackups = new RecordingModule("needs-backups", Set.of(backups.descriptor().id()), new ArrayList<>());
            List.of(backups, schedule, needsBackups).forEach(manager::register);

            manager.loadAll();
            manager.applyMigrations();
            manager.enableAll();

            assertEquals(ModuleState.FAILED, registry.state(backups.descriptor().id()));
            assertEquals(List.of("backups:load", "backups:released"), backups.calls());
            assertEquals(ModuleState.FAILED, registry.state(needsBackups.descriptor().id()));
            assertFalse(needsBackups.calls().contains("needs-backups:enable"));
            assertEquals(ModuleFailure.Reason.TABLES, manager.failures().get(backups.descriptor().id()).reason());
            assertEquals(ModuleFailure.dependency(Set.of(backups.descriptor().id())),
                    manager.failures().get(needsBackups.descriptor().id()));
            assertEquals(ModuleState.ENABLED, registry.state(schedule.descriptor().id()));
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    /** Built-in modules with the shared numbering: nobody can trust the tables after a failure there. */
    @Test
    void aFailingMigrationOfTheSharedNumberingStillEndsTheStart(@TempDir Path dir) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("test.db"), dir);
        try {
            StorageService storage = mock(StorageService.class);
            when(storage.migrations()).thenReturn(new MigrationRunner(dataSource, Logger.getLogger("ModuleManagerTest")));
            ModuleManager manager = managerWithRegistry(new ModuleRegistry(), storage);
            manager.register(new RecordingModule("players").withMigration("", true));

            manager.loadAll();

            assertThrows(IllegalStateException.class, manager::applyMigrations);
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    private static Module failingWith(String name, boolean onLoad, List<String> events) {
        ModuleDescriptor descriptor = ModuleDescriptor.builder(ModuleId.of("test", name), name).build();
        return new Module() {
            @Override
            public ModuleDescriptor descriptor() {
                return descriptor;
            }

            @Override
            public void onLoad(ModuleContext context) {
                if (onLoad) {
                    fail(context);
                }
            }

            @Override
            public void onEnable(ModuleContext context) {
                fail(context);
            }

            private void fail(ModuleContext context) {
                context.resources().closeable(() -> events.add(name + " released"));
                throw new NoSuchMethodError("dev.universaladmin.SomethingRemoved");
            }
        };
    }

    @Test
    void disableReleasesResourcesEvenWhenOnDisableThrows() {
        ModuleRegistry registry = new ModuleRegistry();
        ModuleManager manager = managerWithRegistry(registry);
        List<String> events = new ArrayList<>();
        Module module = new Module() {
            private final ModuleDescriptor descriptor =
                    ModuleDescriptor.builder(ModuleId.of("test", "a"), "A").build();

            @Override
            public ModuleDescriptor descriptor() {
                return descriptor;
            }

            @Override
            public void onEnable(ModuleContext context) {
                context.resources().closeable(() -> events.add("closed"));
            }

            @Override
            public void onDisable(ModuleContext context) {
                events.add("onDisable");
                throw new RuntimeException("boom-disable");
            }
        };
        manager.register(module);
        manager.loadAll();
        manager.enableAll();

        manager.disableAll();

        assertEquals(List.of("onDisable", "closed"), events);
        assertEquals(ModuleState.DISABLED, registry.state(module.descriptor().id()));
    }

    @Test
    void dependenciesAreEnabledBeforeDependents() {
        ModuleRegistry registry = new ModuleRegistry();
        ModuleManager manager = managerWithRegistry(registry);
        List<String> sharedLog = new ArrayList<>();
        ModuleId aId = ModuleId.of("test", "a");
        ModuleId bId = ModuleId.of("test", "b");
        RecordingModule a = new RecordingModule("a", Set.of(), sharedLog);
        RecordingModule b = new RecordingModule("b", Set.of(aId), sharedLog);

        // Register the dependent first to prove the order comes from the
        // dependency graph, not from registration order.
        manager.register(b);
        manager.register(a);

        manager.loadAll();
        manager.enableAll();

        assertEquals(List.of("a:load", "b:load", "a:enable", "b:enable"), sharedLog);
        assertEquals(ModuleState.ENABLED, registry.state(aId));
        assertEquals(ModuleState.ENABLED, registry.state(bId));
    }

    @Test
    void circularDependencyFailsLoadAllLoudly() {
        ModuleRegistry registry = new ModuleRegistry();
        ModuleManager manager = managerWithRegistry(registry);
        ModuleId aId = ModuleId.of("test", "a");
        ModuleId bId = ModuleId.of("test", "b");
        manager.register(new RecordingModule("a", Set.of(bId), new ArrayList<>()));
        manager.register(new RecordingModule("b", Set.of(aId), new ArrayList<>()));

        assertThrows(IllegalStateException.class, manager::loadAll);
    }

    @Test
    void missingDependencyFailsTheModuleWithoutEnablingIt() {
        ModuleRegistry registry = new ModuleRegistry();
        ModuleManager manager = managerWithRegistry(registry);
        ModuleId missing = ModuleId.of("test", "missing");
        RecordingModule needsMissing = new RecordingModule("needs-missing", Set.of(missing), new ArrayList<>());
        manager.register(needsMissing);

        manager.loadAll();
        assertEquals(ModuleState.FAILED, registry.state(needsMissing.descriptor().id()));

        manager.enableAll();
        assertFalse(needsMissing.calls().contains("needs-missing:enable"));
        assertEquals(ModuleFailure.dependency(Set.of(missing)), manager.failures().get(needsMissing.descriptor().id()));
    }

    /** An extension that is fixed and loaded again is not reported for what it was. */
    @Test
    void aModuleThatStartsAfterAllHasNoFailureLeft() {
        ModuleManager manager = managerWithRegistry(new ModuleRegistry());
        ModuleId id = ModuleId.of("test", "extension");

        assertEquals(ModuleState.FAILED, manager.loadAndEnable(new RecordingModule("extension").failOnEnable(), () -> { }));
        assertEquals(ModuleFailure.Reason.ERROR, manager.failures().get(id).reason());

        assertEquals(ModuleState.ENABLED, manager.loadAndEnable(new RecordingModule("extension"), () -> { }));
        assertTrue(manager.failures().isEmpty());
    }

    /** After the start a migration runs right when it is registered, so the module fails while it loads. */
    @Test
    void aFailingMigrationOfAnExtensionIsToldApartFromOtherErrors(@TempDir Path dir) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("test.db"), dir);
        try {
            StorageService storage = mock(StorageService.class);
            when(storage.migrations()).thenReturn(new MigrationRunner(dataSource, Logger.getLogger("ModuleManagerTest")));
            ModuleManager manager = managerWithRegistry(new ModuleRegistry(), storage);
            storage.migrations().runPending();

            assertEquals(ModuleState.FAILED, manager.loadAndEnable(
                    new RecordingModule("extension").withMigration("test:extension", true), () -> storage.migrations().runPending()));

            assertEquals(ModuleFailure.Reason.TABLES, manager.failures().get(ModuleId.of("test", "extension")).reason());
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    private static final class RecordingModule implements Module {

        private final ModuleDescriptor descriptor;
        private final List<String> calls;
        private boolean failOnLoad;
        private boolean failOnEnable;
        private Migration migration;

        RecordingModule(String name) {
            this(name, Set.of(), new ArrayList<>());
        }

        RecordingModule(String name, Set<ModuleId> dependencies, List<String> calls) {
            this.descriptor = ModuleDescriptor.builder(ModuleId.of("test", name), name)
                    .dependsOn(dependencies.toArray(new ModuleId[0]))
                    .build();
            this.calls = calls;
        }

        RecordingModule failOnLoad() {
            failOnLoad = true;
            return this;
        }

        RecordingModule failOnEnable() {
            failOnEnable = true;
            return this;
        }

        RecordingModule withMigration(String namespace, boolean failing) {
            migration = new TestMigration(namespace, failing);
            return this;
        }

        List<String> calls() {
            return calls;
        }

        @Override
        public ModuleDescriptor descriptor() {
            return descriptor;
        }

        @Override
        public void onLoad(ModuleContext context) {
            calls.add(name() + ":load");
            if (migration != null) {
                context.registerMigration(migration);
                context.resources().closeable(() -> calls.add(name() + ":released"));
            }
            if (failOnLoad) {
                throw new RuntimeException("boom-load");
            }
        }

        @Override
        public void onEnable(ModuleContext context) {
            calls.add(name() + ":enable");
            if (failOnEnable) {
                throw new RuntimeException("boom-enable");
            }
        }

        @Override
        public void onDisable(ModuleContext context) {
            calls.add(name() + ":disable");
        }

        private String name() {
            return descriptor.id().key().name();
        }
    }

    private record TestMigration(String namespace, boolean failing) implements Migration {

        @Override
        public int version() {
            return 1;
        }

        @Override
        public String description() {
            return "test table";
        }

        @Override
        public void migrate(Connection connection) throws SQLException {
            if (failing) {
                throw new SQLException("syntax error");
            }
        }
    }
}
