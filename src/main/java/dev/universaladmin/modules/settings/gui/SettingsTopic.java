package dev.universaladmin.modules.settings.gui;

import dev.universaladmin.settings.SettingDefinition;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.bukkit.Material;

/**
 * What the settings menu offers to choose from: things an owner thinks of -
 * freezing, updates, maintenance - instead of the sections of
 * {@code config.yml}. Each covers the paths with one of its prefixes, the
 * longest one wins. Names are in the language files under
 * {@code settings.topic.<id>}.
 */
enum SettingsTopic {

    LANGUAGE(Group.IMPORTANT, Material.KNOWLEDGE_BOOK, null, "general."),
    FEATURES(Group.IMPORTANT, Material.COMPARATOR, null, "modules."),
    UPDATES(Group.IMPORTANT, Material.EXPERIENCE_BOTTLE, null, "update."),
    SHORTCUTS(Group.IMPORTANT, Material.OAK_SIGN, null, "commands."),

    PUNISHMENTS(Group.TEAM, Material.IRON_SWORD, "moderation", "moderation.", "ranks.", "notices."),
    FREEZE(Group.TEAM, Material.PACKED_ICE, "moderation", "moderation.freeze."),
    VANISH(Group.TEAM, Material.GHAST_TEAR, "moderation", "moderation.vanish.", "moderation.staffmode."),
    ALTS(Group.TEAM, Material.SKELETON_SKULL, "moderation", "moderation.alts."),
    REPORTS(Group.TEAM, Material.BELL, "reports", "reports."),
    CHAT(Group.TEAM, Material.PAPER, "chat", "chat.", "chat.protection.commands", "chat.protection.keep-violations"),
    /** Opens the page of the chat protection, which has all of it. */
    CHAT_PROTECTION(Group.TEAM, Material.SHIELD, "chat", "chat.protection."),
    NICK(Group.TEAM, Material.NAME_TAG, "nick", "nick."),

    RESTART(Group.SERVER, Material.REDSTONE_BLOCK, "server", "server."),
    SCHEDULE(Group.SERVER, Material.DAYLIGHT_DETECTOR, "schedule", "schedule."),
    MAINTENANCE(Group.SERVER, Material.IRON_DOOR, "server", "maintenance."),
    PERFORMANCE(Group.SERVER, Material.CLOCK, "performance", "performance."),
    MENUS(Group.SERVER, Material.CHEST, null, "gui."),
    LISTS(Group.SERVER, Material.PLAYER_HEAD, null, "players.", "whitelist."),
    BACKUPS(Group.SERVER, Material.RECOVERY_COMPASS, "backups", "backups."),

    DATABASE(Group.EXPERTS, Material.BOOKSHELF, null, "database."),
    NETWORK(Group.EXPERTS, Material.ENDER_EYE, null, "network."),
    AUDIT(Group.EXPERTS, Material.WRITABLE_BOOK, null, "audit."),
    STATISTICS(Group.EXPERTS, Material.SPYGLASS, null, "telemetry.");

    /** The rows of the settings menu, from what everybody needs to what hardly anybody does. */
    enum Group {
        IMPORTANT, TEAM, SERVER, EXPERTS
    }

    private final Group group;
    private final Material icon;
    private final String module;
    private final List<String> prefixes;

    /** @param module the module that brings these settings - {@code null} if they are always there */
    SettingsTopic(Group group, Material icon, String module, String... prefixes) {
        this.group = group;
        this.icon = icon;
        this.module = module;
        this.prefixes = List.of(prefixes);
    }

    Group group() {
        return group;
    }

    Material icon() {
        return icon;
    }

    /** The switch of the module that brings these settings, if there is one. */
    Optional<String> moduleSwitch() {
        return Optional.ofNullable(module).map(name -> "modules." + name);
    }

    String id() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    /** Where a setting belongs - empty for one of an extension, which has a section of its own. */
    static Optional<SettingsTopic> of(String path) {
        SettingsTopic best = null;
        int length = 0;
        for (SettingsTopic topic : values()) {
            for (String prefix : topic.prefixes) {
                if (prefix.length() > length && path.startsWith(prefix)) {
                    best = topic;
                    length = prefix.length();
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /** {@code settings} by topic, on/off first within each; a topic without any is missing. */
    static Map<SettingsTopic, List<SettingDefinition<?>>> sorted(List<SettingDefinition<?>> settings) {
        Map<SettingsTopic, List<SettingDefinition<?>>> sorted = new EnumMap<>(SettingsTopic.class);
        for (SettingDefinition<?> definition : settings) {
            of(definition.key().configPath()).ifPresent(topic -> sorted.computeIfAbsent(topic, ignored -> new ArrayList<>()).add(definition));
        }
        // What switches the whole topic on and off comes first, the rest stays in the order of config.yml.
        sorted.values().forEach(list -> list.sort(Comparator.comparing(definition -> !definition.key().configPath().endsWith(".enabled"))));
        return sorted;
    }

    /** What belongs to no topic - the settings of extensions - by the first part of the path. */
    static Map<String, List<SettingDefinition<?>>> others(List<SettingDefinition<?>> settings) {
        Map<String, List<SettingDefinition<?>>> others = new LinkedHashMap<>();
        for (SettingDefinition<?> definition : settings) {
            if (of(definition.key().configPath()).isEmpty()) {
                others.computeIfAbsent(SettingsGuiContext.sectionOf(definition), ignored -> new ArrayList<>()).add(definition);
            }
        }
        return others;
    }
}
