package dev.universaladmin.modules.backups.gui;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.backups.BackupService;
import dev.universaladmin.modules.backups.RestoreService;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;

/** What every page of the module needs. */
public record BackupsGuiContext(
        GuiFramework framework,
        MessageService messages,
        TaskScheduler scheduler,
        ActionExecutor actionExecutor,
        SettingsService settings,
        BackupService backups,
        RestoreService restores,
        NetworkService network) {

    BackupTexts texts() {
        return new BackupTexts(messages);
    }
}
