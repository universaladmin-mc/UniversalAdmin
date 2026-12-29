package dev.universaladmin.modules.settings.gui;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.GuiRegistry;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleDescriptor;
import dev.universaladmin.module.ModuleRegistry;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingRegistry;
import dev.universaladmin.settings.SettingsService;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** What every settings page needs - same bundling idea as the other modules' GUI contexts. */
public record SettingsGuiContext(
        GuiFramework framework,
        MessageService messages,
        TaskScheduler scheduler,
        ActionExecutor actionExecutor,
        SettingsService settings,
        SettingRegistry registry,
        GuiRegistry pages,
        ModuleRegistry modules) {

    /**
     * Not offered in the menu and the command's list, because changing them
     * would not do what they say: {@code maintenance.enabled} is only what a
     * fresh installation starts with - the Server page switches maintenance -,
     * {@code web.enabled} has no effect yet, and {@code config-version} is ours.
     */
    private static final Set<String> HIDDEN = Set.of("config-version",
            CoreSettings.MAINTENANCE_ENABLED.configPath(), CoreSettings.WEB_ENABLED.configPath());

    /** What is offered in the menu, in the order it was registered. */
    List<SettingDefinition<?>> offered() {
        return registry.all().stream().filter(definition -> !HIDDEN.contains(definition.key().configPath())).toList();
    }

    /** Every registered setting grouped by the first segment of its config path ({@code gui}, {@code moderation}, ...). */
    public Map<String, List<SettingDefinition<?>>> sections() {
        Map<String, List<SettingDefinition<?>>> sections = new TreeMap<>();
        for (SettingDefinition<?> definition : offered()) {
            sections.computeIfAbsent(sectionOf(definition), ignored -> new java.util.ArrayList<>()).add(definition);
        }
        sections.values().forEach(list -> list.sort(java.util.Comparator.comparing(d -> d.key().configPath())));
        return sections;
    }

    /** The settings of an extension have the name of the extension. */
    String nameOf(String section) {
        return modules.all().stream().map(Module::descriptor).filter(module -> section.equals(module.settingsNamespace()))
                .map(ModuleDescriptor::displayName).findFirst().orElse(section);
    }

    public static String sectionOf(SettingDefinition<?> definition) {
        String path = definition.key().configPath();
        int dot = path.indexOf('.');
        return (dot < 0 ? path : path.substring(0, dot)).toLowerCase(Locale.ROOT);
    }
}
