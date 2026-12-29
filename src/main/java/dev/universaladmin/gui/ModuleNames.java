package dev.universaladmin.gui;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleDescriptor;
import dev.universaladmin.module.ModuleRegistry;
import java.util.Optional;

/** What a module is called in the menus: one word per thing, wherever it is mentioned. */
public final class ModuleNames {

    private ModuleNames() {
    }

    /**
     * The name on the main menu, in the language of the menu being drawn;
     * what an extension calls itself; the plain key if there is neither.
     *
     * @param module the name without its namespace, e.g. {@code players}
     */
    public static String name(MessageService messages, ModuleRegistry registry, String module) {
        Optional<ModuleDescriptor> descriptor = registry.all().stream().map(Module::descriptor)
                .filter(candidate -> candidate.id().key().name().equals(module)).findFirst();
        String namespace = descriptor.map(known -> known.id().key().namespace()).orElse("core");
        MessageKey key = MessageKey.of("menu." + namespace + "." + module + ".name");
        return messages.has(key) ? messages.get(key) : descriptor.map(ModuleDescriptor::displayName).orElse(module);
    }
}
