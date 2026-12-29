package dev.universaladmin.modules.chat.protection;

import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionEvent;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.module.ModuleContext;
import dev.universaladmin.modules.chat.ChatService;
import dev.universaladmin.modules.chat.protection.action.ProtectionActions;
import dev.universaladmin.modules.chat.protection.command.FilterCommand;
import dev.universaladmin.modules.chat.protection.gui.ProtectionGuiContext;
import dev.universaladmin.modules.chat.protection.gui.ProtectionPage;
import dev.universaladmin.modules.chat.protection.gui.ViolationListPage;
import dev.universaladmin.modules.chat.protection.gui.ViolationsPlayerMenuEntry;
import dev.universaladmin.modules.chat.protection.jdbc.JdbcViolationRepository;
import dev.universaladmin.settings.ReloadConfigAction;
import dev.universaladmin.settings.SettingChange;
import dev.universaladmin.settings.SettingKey;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.bukkit.plugin.Plugin;

/**
 * Puts the chat protection together and registers it with the Chat module:
 * settings, permissions, actions, the listener, the menu and {@code /admin
 * filter}. See ADR 0031.
 */
public final class ChatProtectionSupport {

    /** Every five minutes: old violations, and what the rules remembered about players. */
    private static final long SWEEP_TICKS = 5 * 60 * 20L;

    private ChatProtectionSupport() {
    }

    public static void registerMigrations(ModuleContext context) {
        context.registerMigration(new ChatViolationsMigration());
    }

    /** Call after the module registered its own chat listener - see {@link ProtectionListener}. */
    public static void register(ModuleContext context, String module, ChatService chat) {
        var platform = context.platform();
        ProtectionSettings.all().forEach(context::registerSetting);
        ProtectionPermissions.all().forEach(context::registerPermission);

        ProtectionNotices notices = new ProtectionNotices(
                platform.messages(), platform.commands(), platform.scheduler(), platform.network(), platform.settings(), context.logger(),
                platform.alerts());
        context.registerAlert(ProtectionNotices.ALERT);
        BlockedWordsFile words = words(context, notices);
        ChatProtection protection = new ChatProtection(platform.settings(), words::words, Clock.systemUTC());
        platform.network().subscribe(ProtectionNotices.NETWORK_TOPIC, notices);
        context.resources().closeable(() -> platform.network().unsubscribe(ProtectionNotices.NETWORK_TOPIC, notices));
        ViolationService violations = new ViolationService(platform.settings(),
                new JdbcViolationRepository(platform.storage().dataSource(), platform.scheduler()), platform.services(), platform.messages(),
                notices, () -> platform.network().enabled() ? platform.network().serverName() : null, context.logger(),
                Clock.systemUTC());

        registerActions(context, module, words);
        context.registerListener(new ProtectionListener(
                protection, violations, platform.messages(), platform.settings(), platform.services(), chat));
        ProtectionTexts texts = new ProtectionTexts(platform.messages(), platform.settings(), words);
        TextTrial trial = new TextTrial(protection, texts, platform.messages());
        ProtectionGuiContext gui = new ProtectionGuiContext(platform.guiFramework(), platform.messages(), platform.scheduler(),
                platform.actionExecutor(), platform.settings(), platform.services(), violations, words, texts, trial);
        context.registerPage(new ProtectionPage(gui));
        context.registerPage(new ViolationListPage(gui, null));
        context.registerPlayerMenuEntry(new ViolationsPlayerMenuEntry(gui));
        context.registerCommand(new FilterCommand(protection, trial, words, texts, platform.settings()));
        context.resources().task(platform.plugin().getServer().getScheduler().runTaskTimer(
                platform.plugin(), () -> sweep(protection, violations, context.logger()), SWEEP_TICKS, SWEEP_TICKS));
    }

    private static void registerActions(ModuleContext context, String module, BlockedWordsFile words) {
        var platform = context.platform();
        context.registerAction(ActionDefinition.builder(new ProtectionActions.ChangeSettings(
                        platform.settings(), platform.scheduler(), platform.messages()))
                .permission(ProtectionPermissions.MANAGE)
                .module(module)
                .auditArgs(change -> List.of("text:" + change.subject().value()))
                .auditSummary(change -> "Changed the chat protection: " + change.values().keySet().stream()
                        .map(SettingKey::configPath).collect(Collectors.joining(", ")))
                .auditDetails((change, result) -> result instanceof ActionResult.Success<List<SettingChange>> success
                        ? AuditDetails.builder().oldValue(describe(success.value(), SettingChange::oldValue))
                                .newValue(describe(success.value(), SettingChange::newValue)).build()
                        : AuditDetails.EMPTY)
                .build());
        context.registerAction(ActionDefinition.builder(new ProtectionActions.AddWord(words, platform.scheduler()))
                .permission(ProtectionPermissions.MANAGE)
                .module(module)
                .auditArgs(entry -> List.of(entry.trim()))
                .auditSummary(entry -> "Added the blocked word " + entry.trim())
                .build());
        context.registerAction(ActionDefinition.builder(new ProtectionActions.RemoveWord(words, platform.scheduler()))
                .permission(ProtectionPermissions.MANAGE)
                .module(module)
                .auditArgs(entry -> List.of(entry.trim()))
                .auditSummary(entry -> "Removed the blocked word " + entry.trim())
                .build());
    }

    /** "caps.percent: 70, caps.reaction: replace". */
    private static String describe(List<SettingChange> changes, Function<SettingChange, String> value) {
        return changes.stream()
                .map(change -> change.definition().key().configPath().substring("chat.protection.".length()) + ": " + value.apply(change))
                .collect(Collectors.joining(", "));
    }

    /** The word list, written with its explanation on the first start and read again with every {@code /admin reload}. */
    private static BlockedWordsFile words(ModuleContext context, ProtectionNotices notices) {
        Plugin plugin = context.platform().plugin();
        Path file = plugin.getDataFolder().toPath().resolve(BlockedWordsFile.FILE_NAME);
        if (Files.notExists(file)) {
            try (InputStream defaults = plugin.getResource(BlockedWordsFile.FILE_NAME)) {
                Files.createDirectories(file.getParent());
                Files.copy(defaults, file);
            } catch (IOException e) {
                context.logger().warning("Could not write " + BlockedWordsFile.FILE_NAME + ": " + e.getMessage());
            }
        }
        BlockedWordsFile words = new BlockedWordsFile(file, context.logger(), notices::switchedOff);
        words.reload();
        context.subscribe(event -> {
            if (event instanceof ActionEvent.Executed<?, ?> executed && executed.id().equals(ReloadConfigAction.ID)) {
                words.reload();
            }
        });
        return words;
    }

    private static void sweep(ChatProtection protection, ViolationService violations, Logger logger) {
        protection.sweep();
        violations.sweep().exceptionally(error -> {
            logger.log(Level.WARNING, "Could not delete old chat violations", error);
            return 0;
        });
    }
}
