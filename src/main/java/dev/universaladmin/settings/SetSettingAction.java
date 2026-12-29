package dev.universaladmin.settings;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.config.ConfigFileException;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Changes (or, with a {@code null} value, resets) one setting in-game - the
 * single path behind the settings GUI and {@code /admin settings set|reset}.
 * Writes {@code config.yml} off the main thread, like {@link ReloadConfigAction}.
 *
 * <p>The settings module cannot be switched off this way: this menu and this
 * command would be gone after the next restart, and with them the way back.
 *
 * <p>Sensitive settings ({@link SettingDefinition#sensitive()}, e.g. the
 * database password) can never be changed this way - only in the file.
 */
public final class SetSettingAction implements Action<SetSettingAction.Input, SettingChange> {

    public static final ActionId ID = ActionId.core("settings.set");

    /**
     * @param path  the setting's config path, e.g. {@code moderation.reasons.presets}
     * @param value the new value as typed, or {@code null} to reset it to its default
     */
    public record Input(String path, String value) {
    }

    private final SettingsService settings;
    private final SettingRegistry registry;
    private final TaskScheduler scheduler;
    private final MessageService messages;

    /** @param messages to know which settings and values have a name; the texts are made by whoever shows the result */
    public SetSettingAction(SettingsService settings, SettingRegistry registry, TaskScheduler scheduler, MessageService messages) {
        this.settings = settings;
        this.registry = registry;
        this.scheduler = scheduler;
        this.messages = messages;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<SettingChange>> execute(ActionContext context, Input input) {
        Optional<SettingDefinition<?>> definition = registry.byPath(input.path());
        if (definition.isEmpty()) {
            return CompletableFuture.completedFuture(ActionResult.failure(
                    ActionResult.FailureReason.NOT_FOUND, MessageKey.of("settings.action.unknown"), input.path()));
        }
        if (definition.get().sensitive()) {
            return CompletableFuture.completedFuture(ActionResult.failure(
                    ActionResult.FailureReason.NOT_PERMITTED, MessageKey.of("settings.action.sensitive"), input.path()));
        }
        if (locksOut(definition.get(), input.value())) {
            return CompletableFuture.completedFuture(ActionResult.failure(
                    ActionResult.FailureReason.CONFLICT, MessageKey.of("settings.action.locks-out"), input.path()));
        }
        return scheduler.supplyAsync(() -> {
            try {
                SettingChange change = input.value() == null
                        ? settings.reset(input.path())
                        : settings.set(input.path(), input.value());
                String key = change.oldValue().equals(change.newValue()) ? "settings.unchanged"
                        : change.pendingRestart() ? "settings.changed-restart" : "settings.changed";
                return ActionResult.success(change, MessageKey.of(key),
                        name(input.path()), value(input.path(), change.oldValue()), value(input.path(), change.newValue()));
            } catch (SettingParseException e) {
                return ActionResult.<SettingChange>failure(ActionResult.FailureReason.VALIDATION,
                        MessageKey.of("settings.action.invalid"), name(input.path()), e.getMessage());
            } catch (ConfigFileException e) {
                return ActionResult.<SettingChange>failure(ActionResult.FailureReason.INTERNAL_ERROR,
                        MessageKey.of("settings.action.not-saved"), name(input.path()), e.getMessage());
            }
        });
    }

    private Object name(String path) {
        return SettingTexts.nameKey(messages, path).map(Object.class::cast).orElse(path);
    }

    private Object value(String path, String formatted) {
        return SettingTexts.valueKey(messages, path, formatted).map(Object.class::cast)
                .orElseGet(() -> SettingTexts.value(messages, path, formatted));
    }

    private static boolean locksOut(SettingDefinition<?> definition, String value) {
        return definition.key().equals(CoreSettings.MODULE_SETTINGS_ENABLED) && value != null && "false".equalsIgnoreCase(value.trim());
    }
}
