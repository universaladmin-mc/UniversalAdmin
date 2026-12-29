package dev.universaladmin.modules.chat.protection.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.config.ConfigFileException;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.chat.protection.BlockedWordsFile;
import dev.universaladmin.modules.chat.protection.ProtectionSettings;
import dev.universaladmin.modules.chat.protection.detect.InvalidEntryException;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingChange;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingParseException;
import dev.universaladmin.settings.SettingTexts;
import dev.universaladmin.settings.SettingValue;
import dev.universaladmin.settings.SettingsService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Changes to the chat protection: its settings and the word list. Both write
 * files, so all of them work off the main thread.
 */
public final class ProtectionActions {

    public static final ActionId CHANGE = ActionId.core("chat.protection.change");
    public static final ActionId ADD_WORD = ActionId.core("chat.protection.word-add");
    public static final ActionId REMOVE_WORD = ActionId.core("chat.protection.word-remove");

    private ProtectionActions() {
    }

    /**
     * New values for one part of the chat protection.
     *
     * @param subject the text key of what is changed, e.g. a rule's name - for the audit log
     * @param values  each setting's new value, as it would be typed into {@code config.yml}
     */
    public record Change(MessageKey subject, Map<SettingKey<?>, String> values) {

        /** All rules at once. */
        public static Change mainSwitch(boolean on) {
            return new Change(MessageKey.of("chat.protection.gui.main"), Map.of(ProtectionSettings.ENABLED, Boolean.toString(on)));
        }
    }

    /**
     * Writes several settings at once - all of them, or none if one is not
     * valid; the result lists what was changed. Not {@code settings.set},
     * because a moderator who looks after the chat is not necessarily allowed
     * to change every setting of the server.
     */
    public static final class ChangeSettings implements Action<Change, List<SettingChange>> {

        private static final String SECTION = "chat.protection.";

        private final SettingsService settings;
        private final TaskScheduler scheduler;
        private final MessageService messages;

        /** @param messages to know which settings have a name */
        public ChangeSettings(SettingsService settings, TaskScheduler scheduler, MessageService messages) {
            this.settings = settings;
            this.scheduler = scheduler;
            this.messages = messages;
        }

        @Override
        public ActionId id() {
            return CHANGE;
        }

        @Override
        public CompletableFuture<ActionResult<List<SettingChange>>> execute(ActionContext context, Change change) {
            Map<String, String> values = new LinkedHashMap<>();
            for (Map.Entry<SettingKey<?>, String> value : change.values().entrySet()) {
                String path = value.getKey().configPath();
                if (!path.startsWith(SECTION)) {
                    return CompletableFuture.completedFuture(ActionResult.failure(FailureReason.NOT_PERMITTED,
                            MessageKey.of("settings.action.unknown"), path));
                }
                try {
                    if (differs(settings.getValue(value.getKey()), value.getValue())) {
                        values.put(path, value.getValue());
                    }
                } catch (SettingParseException e) {
                    return CompletableFuture.completedFuture(invalid(path, e));
                }
            }
            if (values.isEmpty()) {
                return CompletableFuture.completedFuture(
                        ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("chat.protection.unchanged")));
            }
            return scheduler.supplyAsync(() -> {
                List<SettingChange> changes = new ArrayList<>();
                for (Map.Entry<String, String> value : values.entrySet()) {
                    try {
                        changes.add(settings.set(value.getKey(), value.getValue()));
                    } catch (SettingParseException e) {
                        return invalid(value.getKey(), e);
                    } catch (ConfigFileException e) {
                        return ActionResult.failure(FailureReason.INTERNAL_ERROR,
                                MessageKey.of("settings.action.not-saved"), SettingTexts.label(messages, value.getKey()), e.getMessage());
                    }
                }
                if (values.containsKey(ProtectionSettings.ENABLED.configPath())) {
                    return ActionResult.success(List.copyOf(changes), settings.get(ProtectionSettings.ENABLED)
                            ? MessageKey.of("chat.protection.switched-on") : MessageKey.of("chat.protection.switched-off"));
                }
                return ActionResult.success(List.copyOf(changes), MessageKey.of("chat.protection.changed"), change.subject());
            });
        }

        private static <T> boolean differs(SettingValue<T> current, String raw) throws SettingParseException {
            SettingDefinition<T> setting = current.definition();
            T wanted = setting.type().parseText(raw);
            Optional<String> problem = setting.validator().validate(wanted);
            if (problem.isPresent()) {
                throw new SettingParseException(problem.get());
            }
            return !wanted.equals(current.value());
        }

        private ActionResult<List<SettingChange>> invalid(String path, SettingParseException problem) {
            return ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("settings.action.invalid"),
                    SettingTexts.label(messages, path), problem.getMessage());
        }
    }

    /** Adds an entry to the word list; it applies at once. */
    public static final class AddWord implements Action<String, Void> {

        private final BlockedWordsFile words;
        private final TaskScheduler scheduler;

        public AddWord(BlockedWordsFile words, TaskScheduler scheduler) {
            this.words = words;
            this.scheduler = scheduler;
        }

        @Override
        public ActionId id() {
            return ADD_WORD;
        }

        @Override
        public CompletableFuture<ActionResult<Void>> execute(ActionContext context, String entry) {
            return scheduler.supplyAsync(() -> {
                try {
                    return words.add(entry)
                            ? ActionResult.<Void>success(null, MessageKey.of("chat.protection.words.added"), entry.trim())
                            : ActionResult.<Void>failure(FailureReason.CONFLICT, MessageKey.of("chat.protection.words.known"), entry.trim());
                } catch (InvalidEntryException e) {
                    return ActionResult.<Void>failure(FailureReason.VALIDATION,
                            MessageKey.of("chat.protection.words.problem." + e.problem().id()), e.detail());
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
    }

    /** Takes an entry off the word list; it applies at once. */
    public static final class RemoveWord implements Action<String, Void> {

        private final BlockedWordsFile words;
        private final TaskScheduler scheduler;

        public RemoveWord(BlockedWordsFile words, TaskScheduler scheduler) {
            this.words = words;
            this.scheduler = scheduler;
        }

        @Override
        public ActionId id() {
            return REMOVE_WORD;
        }

        @Override
        public CompletableFuture<ActionResult<Void>> execute(ActionContext context, String entry) {
            return scheduler.supplyAsync(() -> {
                try {
                    Optional<String> removed = words.remove(entry);
                    return removed.isPresent()
                            ? ActionResult.<Void>success(null, MessageKey.of("chat.protection.words.removed"), removed.get())
                            : ActionResult.<Void>failure(FailureReason.NOT_FOUND, MessageKey.of("chat.protection.words.unknown"), entry.trim());
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
    }
}
