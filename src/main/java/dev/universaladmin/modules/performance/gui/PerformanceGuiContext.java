package dev.universaladmin.modules.performance.gui;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.performance.PerformanceSamplingService;
import dev.universaladmin.modules.performance.PerformanceSamplingService.ClearPreview;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.util.List;
import net.kyori.adventure.text.Component;

/** The dependencies every Performance GUI page needs, bundled into one constructor parameter - same reasoning as {@code ServerGuiContext}. */
public record PerformanceGuiContext(
        GuiFramework framework,
        MessageService messages,
        TaskScheduler scheduler,
        ActionExecutor actionExecutor,
        SettingsService settings,
        PerformanceSamplingService samplingService) {

    /** What is asked before a clear: how much goes - and how much of it somebody may miss. */
    List<Component> preview(ClearPreview preview, Component count) {
        return preview.lasting() == 0 ? List.of(count) : List.of(count, ComponentMessages.render(
                messages.get(MessageKey.of("performance.gui.entities.clear-lasting"), Integer.toString(preview.lasting()))));
    }
}
