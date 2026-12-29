package dev.universaladmin.doctor;

import dev.universaladmin.doctor.ServerFacts.PluginFact;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleFailure;
import dev.universaladmin.module.ModuleId;
import dev.universaladmin.module.ModuleRegistry;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingsService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * {@code doctor-report.txt}: what somebody who is asked for help wants to know
 * about the server. Put together from a list of what may be in it - versions,
 * modules, plugins, the doctor's lines and settings that are a switch, a
 * duration, one of a few words or - of UniversalAdmin itself - a number. Free
 * text of any origin stays out, because a token, an address or a player's name
 * can be in there, and so do the numbers of extensions: an account has one.
 */
final class DoctorReportFile {

    static final String NAME = "doctor-report.txt";

    /** Numbers and words that say where the database is. */
    private static final Set<String> WITHHELD = Set.of(CoreSettings.DATABASE_HOST.configPath(), CoreSettings.DATABASE_PORT.configPath(),
            CoreSettings.DATABASE_NAME.configPath(), CoreSettings.DATABASE_USERNAME.configPath(),
            CoreSettings.DATABASE_PASSWORD.configPath());
    private static final String NOT_SHOWN = "(not shown)";
    private static final int STACK_FRAMES = 3;

    /** What the server runs on, e.g. {@code Paper} and {@code git-Paper-130}. */
    record Versions(String plugin, String server, String minecraft, String java, String system, String database, boolean network) {
    }

    private final Path folder;
    private final MessageService messages;

    DoctorReportFile(Path folder, MessageService messages) {
        this.folder = folder;
        this.messages = messages;
    }

    /** Replaces the last one. Blocking file access. */
    synchronized Path write(String content) throws IOException {
        Path file = folder.resolve(NAME);
        Path next = folder.resolve(NAME + ".tmp");
        try {
            Files.writeString(next, content, StandardCharsets.UTF_8);
            Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(next);
        }
        return file;
    }

    /** @param ownSettings the paths of the settings that are UniversalAdmin's own */
    String text(Instant now, Versions versions, DoctorReport report, ModuleRegistry modules, Map<ModuleId, ModuleFailure> failures,
            List<PluginFact> plugins, Collection<SettingDefinition<?>> definitions, Set<String> ownSettings, SettingsService settings) {
        StringBuilder out = new StringBuilder();
        out.append("UniversalAdmin doctor report, ").append(now.truncatedTo(ChronoUnit.SECONDS)).append("\n\n");
        out.append("This file is only on your server, nothing was uploaded. Look through it before you share it.\n");
        out.append("Passwords, tokens, addresses, player names and free texts from settings are left out.\n");

        section(out, "Versions");
        entry(out, "UniversalAdmin", versions.plugin());
        entry(out, "Server", versions.server());
        entry(out, "Minecraft", versions.minecraft());
        entry(out, "Java", versions.java());
        entry(out, "System", versions.system());
        entry(out, "Database", versions.database());
        entry(out, "Network mode", versions.network() ? "on" : "off");

        section(out, "Doctor");
        DoctorTexts texts = DoctorTexts.forReport(messages);
        for (DoctorLine line : report.lines()) {
            out.append('[').append(texts.status(line.result().status())).append("] ")
                    .append(texts.name(line)).append(": ").append(texts.text(line)).append('\n');
        }

        section(out, "Modules");
        modules.all().stream().sorted(Comparator.comparing(module -> module.descriptor().id().toString()))
                .forEach(module -> module(out, module, modules, failures.get(module.descriptor().id())));

        section(out, "Plugins");
        for (PluginFact plugin : plugins) {
            entry(out, plugin.name(), plugin.version() + (plugin.running() ? "" : " (not running)"));
        }

        section(out, "Settings");
        definitions.stream().sorted(Comparator.comparing(definition -> definition.key().configPath()))
                .forEach(definition -> entry(out, definition.key().configPath(),
                        value(definition, ownSettings.contains(definition.key().configPath()), settings)));
        return out.toString();
    }

    private static void module(StringBuilder out, Module module, ModuleRegistry modules, ModuleFailure failure) {
        ModuleId id = module.descriptor().id();
        entry(out, id.toString(), modules.state(id).toString());
        if (failure == null) {
            return;
        }
        if (failure.error() == null) {
            out.append("  needs ").append(failure.missing().stream().map(ModuleId::toString).sorted().toList()).append('\n');
            return;
        }
        LinkageError missing = ErrorText.notFound(failure.error()).orElse(null);
        Throwable shown = missing != null ? missing : ErrorText.cause(failure.error());
        out.append("  ").append(ErrorText.of(shown).inReport());
        if (missing != null) {
            out.append(": ").append(missing.getMessage());
        }
        out.append('\n');
        Arrays.stream(shown.getStackTrace()).limit(STACK_FRAMES)
                .forEach(frame -> out.append("  at ").append(frame).append('\n'));
    }

    private static <T> String value(SettingDefinition<T> definition, boolean own, SettingsService settings) {
        if (definition.sensitive() || WITHHELD.contains(definition.key().configPath())) {
            return NOT_SHOWN;
        }
        T value = settings.get(definition.key());
        boolean harmless = value instanceof Boolean || value instanceof Duration || value instanceof Enum<?> || own && value instanceof Number;
        if (harmless || definition.key().equals(CoreSettings.LANGUAGE)) {
            return definition.type().format(value);
        }
        return Objects.equals(value, definition.defaultValue()) ? "(default)" : "(changed, not shown)";
    }

    private static void section(StringBuilder out, String title) {
        out.append("\n== ").append(title).append(" ==\n");
    }

    private static void entry(StringBuilder out, String name, String value) {
        out.append(name).append(": ").append(value.replaceAll("\\R", " ")).append('\n');
    }
}
