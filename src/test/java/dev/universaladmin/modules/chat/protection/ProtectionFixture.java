package dev.universaladmin.modules.chat.protection;

import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingRegistry;
import dev.universaladmin.settings.YamlSettingsService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;

/** What the tests of this package share: real settings from a config in memory, and a clock that is set by hand. */
final class ProtectionFixture {

    static final class ManualClock extends Clock {

        private Instant now = Instant.parse("2026-01-01T12:00:00Z");

        void pass(Duration time) {
            now = now.plus(time);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    static final TaskScheduler IMMEDIATE = new TaskScheduler() {
        @Override
        public <T> CompletableFuture<T> supplyAsync(Supplier<T> task) {
            return CompletableFuture.completedFuture(task.get());
        }

        @Override
        public CompletableFuture<Void> runAsync(Runnable task) {
            task.run();
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void runOnMainThread(Runnable task) {
            task.run();
        }

        @Override
        public void close() {
        }
    };

    final ManualClock clock = new ManualClock();
    final YamlConfiguration config = new YamlConfiguration();
    final YamlSettingsService settings;

    ProtectionFixture() {
        SettingRegistry registry = new SettingRegistry();
        ProtectionSettings.all().forEach(registry::register);
        settings = new YamlSettingsService(registry, () -> config, Logger.getAnonymousLogger());
    }

    /** Changes a setting below {@code chat.protection.} as an edited config.yml and a reload would. */
    ProtectionFixture with(String path, Object value) {
        config.set("chat.protection." + path, value);
        settings.reload();
        return this;
    }
}
