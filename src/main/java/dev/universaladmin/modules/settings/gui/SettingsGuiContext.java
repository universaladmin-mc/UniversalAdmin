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
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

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

    /** The namespace of everything that is built in. */
    private static final String CORE = "core";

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

    /**
     * The settings of an extension have the name of the extension. Usually its module says that they are its own
     * ({@link ModuleDescriptor#settingsNamespace()}); one that does not is found by its id, or by the id its settings
     * are registered with - unless these are in several sections, which would then all have the same name.
     */
    String nameOf(String section) {
        List<ModuleDescriptor> descriptors = modules.all().stream().map(Module::descriptor).toList();
        return named(descriptors, module -> section.equalsIgnoreCase(module.settingsNamespace()))
                .or(() -> named(descriptors, module -> section.equalsIgnoreCase(module.id().key().name())))
                .or(() -> named(descriptors, module -> section.equalsIgnoreCase(module.id().key().namespace())))
                .or(() -> owner(section).flatMap(owner -> named(descriptors, module -> owner.equals(module.id().key().namespace()))))
                .orElseGet(() -> capitalised(section));
    }

    private static Optional<String> named(List<ModuleDescriptor> modules, Predicate<ModuleDescriptor> which) {
        return modules.stream().filter(which).map(ModuleDescriptor::displayName).findFirst();
    }

    /** Whose settings are in {@code section} and nowhere else. The ones of the core are nobody's. */
    private Optional<String> owner(String section) {
        List<SettingDefinition<?>> offered = offered();
        return offered.stream().filter(setting -> section.equals(sectionOf(setting))).map(setting -> setting.key().namespace()).findFirst()
                .filter(owner -> !owner.equals(CORE))
                .filter(owner -> offered.stream().filter(setting -> owner.equals(setting.key().namespace()))
                        .allMatch(setting -> section.equals(sectionOf(setting))));
    }

    private static String capitalised(String section) {
        return section.isEmpty() ? section : section.substring(0, 1).toUpperCase(Locale.ROOT) + section.substring(1).replace('-', ' ');
    }

    public static String sectionOf(SettingDefinition<?> definition) {
        String path = definition.key().configPath();
        int dot = path.indexOf('.');
        return (dot < 0 ? path : path.substring(0, dot)).toLowerCase(Locale.ROOT);
    }
}
