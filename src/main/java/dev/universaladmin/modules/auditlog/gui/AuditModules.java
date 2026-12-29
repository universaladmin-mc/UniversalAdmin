package dev.universaladmin.modules.auditlog.gui;

import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.audit.StaffCommandListener;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.module.ModuleDescriptor;
import dev.universaladmin.module.ModuleRegistry;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import net.kyori.adventure.text.Component;

/** The modules audit entries can come from, and what they are called in the menu. */
final class AuditModules {

    /** Always offered - what a module did stays in the log when it is switched off. */
    private static final List<String> BUILT_IN = List.of("players", "moderation", "server", "worlds", "whitelist", "performance",
            "settings", "reports", "chat", "nick", "backups", "network", StaffCommandListener.MODULE);

    private AuditModules() {
    }

    /** The built-in ones, then every other module (of an extension) with an action the audit log records. */
    static List<String> all(ActionRegistry actions) {
        Set<String> modules = new LinkedHashSet<>(BUILT_IN);
        actions.all().stream().filter(ActionDefinition::audited).map(ActionDefinition::module)
                .filter(Objects::nonNull).sorted().forEach(modules::add);
        return List.copyOf(modules);
    }

    /** The name the main menu shows for the module; the plain key if there is none. */
    static Component name(MessageService messages, ModuleRegistry registry, String module) {
        Optional<ModuleDescriptor> descriptor = registry.all().stream()
                .map(dev.universaladmin.module.Module::descriptor)
                .filter(candidate -> candidate.id().key().name().equals(module))
                .findFirst();
        String namespace = descriptor.map(known -> known.id().key().namespace()).orElse("core");
        MessageKey key = MessageKey.of("menu." + namespace + "." + module + ".name");
        if (messages.has(key)) {
            return ComponentMessages.render(messages.get(key));
        }
        return Component.text(descriptor.map(ModuleDescriptor::displayName).orElse(module));
    }
}
