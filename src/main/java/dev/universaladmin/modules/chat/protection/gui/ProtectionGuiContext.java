package dev.universaladmin.modules.chat.protection.gui;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.chat.protection.BlockedWordsFile;
import dev.universaladmin.modules.chat.protection.ProtectionTexts;
import dev.universaladmin.modules.chat.protection.TextTrial;
import dev.universaladmin.modules.chat.protection.ViolationService;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;

/** What the pages of the chat protection share. */
public record ProtectionGuiContext(
        GuiFramework framework,
        MessageService messages,
        TaskScheduler scheduler,
        ActionExecutor actions,
        SettingsService settings,
        ServiceRegistry services,
        ViolationService violations,
        BlockedWordsFile words,
        ProtectionTexts texts,
        TextTrial trial) {
}
