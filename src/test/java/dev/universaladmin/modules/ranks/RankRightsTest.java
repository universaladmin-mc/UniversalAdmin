package dev.universaladmin.modules.ranks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mockStatic;

import dev.universaladmin.command.builtin.CorePermissions;
import dev.universaladmin.module.BuiltInModules;
import dev.universaladmin.permission.ExtensionRights;
import dev.universaladmin.permission.PermissionNode;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

/** What comes with a rank is a promise to everybody who gave somebody one. */
class RankRightsTest {

    /** Permissions that come with no rank. */
    private static final Set<String> IN_NO_RANK = Set.of(
            "universaladmin.reports.create", // everybody has it
            // Staff write like everybody else, unless the owner decides otherwise.
            "universaladmin.chat.protection.bypass", "universaladmin.chat.protection.bypass.advertising",
            "universaladmin.chat.protection.bypass.words", "universaladmin.chat.protection.bypass.flood",
            "universaladmin.chat.protection.bypass.repeat", "universaladmin.chat.protection.bypass.stretched-letters",
            "universaladmin.chat.protection.bypass.caps",
            "uarank.helper", "uarank.moderator", "uarank.admin", "uarank.owner", "uarank.every-permission");

    /**
     * Servers update on their own, and nobody is given a right by an update:
     * a permission added to {@link RankRights} is listed in
     * {@link RankRights#SINCE} as well, and this file stays as it is.
     */
    @Test
    void theRightsOfAVersionDoNotChange() throws IOException {
        List<String> now = new ArrayList<>();
        for (StaffRank rank : StaffRank.values()) {
            rank.rights(RankRights.FIRST).forEach(right -> now.add(rank.name().toLowerCase(Locale.ROOT) + " " + right.value()));
        }
        try (InputStream file = RankRightsTest.class.getResourceAsStream("/ranks/rights-2.3.txt")) {
            assertEquals(new String(file.readAllBytes(), StandardCharsets.UTF_8).lines().toList(), now);
        }
    }

    @Test
    void whatCameLaterIsAddedByTheOwner() {
        RightsVersion schedule = new RightsVersion(2, 4);
        assertEquals(List.of(), added(StaffRank.HELPER, RankRights.FIRST, schedule));
        assertEquals(List.of("schedule.view"), added(StaffRank.MODERATOR, RankRights.FIRST, schedule));
        assertEquals(List.of("schedule.view", "schedule.manage"), added(StaffRank.ADMIN, RankRights.FIRST, schedule));
        assertEquals(List.of("schedule.view", "schedule.manage", "schedule.commands", "schedule.network"),
                added(StaffRank.OWNER, RankRights.FIRST, schedule));

        RightsVersion menus = new RightsVersion(2, 5);
        assertEquals(List.of(), added(StaffRank.HELPER, schedule, menus));
        assertEquals(List.of(), added(StaffRank.MODERATOR, schedule, menus));
        assertEquals(List.of("performance.teleport", "doctor"), added(StaffRank.ADMIN, schedule, menus));
        assertEquals(List.of("performance.teleport", "doctor"), added(StaffRank.OWNER, schedule, menus));

        RightsVersion extensions = new RightsVersion(2, 6);
        assertEquals(List.of("coreprotect.lookup", "worldguard.view", "voicechat.staffgroup"), added(StaffRank.HELPER, menus, extensions));
        for (StaffRank rank : StaffRank.values()) {
            assertTrue(rank.rights(menus).stream().noneMatch(ExtensionRights::isOne), rank.name());
            assertEquals(rank.rights(), rank.rights(RankRights.NEWEST));
        }
    }

    /** Looking from the lowest rank on, changing from the admins on, and what gives more than it seems to only for owners. */
    @Test
    void whatIsEasilyAbusedInAnExtensionIsLeftToTheOwner() {
        for (String name : List.of("vault.give", "vault.take", "vault.set", "coreprotect.rollback.everybody", "worldguard.flags", "discord.manage")) {
            assertFalse(RankRights.ADMIN.contains(PermissionNode.core(name)), name);
            assertTrue(RankRights.OWNER.contains(PermissionNode.core(name)), name);
        }
        for (String name : List.of("coreprotect.rollback", "worldguard.members", "worldguard.delete", "minimotd.texts", "vault.view")) {
            assertFalse(RankRights.MODERATOR.contains(PermissionNode.core(name)), name);
        }
    }

    /** The extensions are in repositories of their own: their pages here have to list the same permissions. */
    @Test
    void theOfficialExtensionsHaveNoOtherPermissions() throws IOException {
        Set<String> documented = new TreeSet<>();
        try (Stream<Path> pages = Files.list(Path.of("docs/extensions"))) {
            for (Path page : pages.toList()) {
                String extension = page.getFileName().toString().replace(".md", "");
                Matcher nodes = Pattern.compile("`(universaladmin\\." + extension + "\\.[a-z.]+)`").matcher(Files.readString(page));
                while (nodes.find()) {
                    documented.add(nodes.group(1));
                }
            }
        }
        assertEquals(documented, RankRights.OWNER.stream().filter(ExtensionRights::isOne).map(PermissionNode::value)
                .collect(Collectors.toCollection(TreeSet::new)));
    }

    private static List<String> added(StaffRank rank, RightsVersion from, RightsVersion to) {
        List<PermissionNode> before = rank.rights(from);
        return rank.rights(to).stream().filter(right -> !before.contains(right))
                .map(right -> right.value().replace("universaladmin.", "")).toList();
    }

    @Test
    void theDocsListTheSame() throws IOException {
        String page = Files.readString(Path.of("docs/user/team.md"));
        List<PermissionNode> lower = List.of();
        for (StaffRank rank : StaffRank.values()) {
            String added = rank.rights().subList(lower.size(), rank.rights().size()).stream().map(PermissionNode::value)
                    .collect(Collectors.joining("\n"));
            String name = rank.name().charAt(0) + rank.name().substring(1).toLowerCase(Locale.ROOT);
            assertTrue(page.contains("**" + name + "**\n\n```\n" + added + "\n```"), rank.name());
            lower = rank.rights();
        }
    }

    @Test
    void everyPermissionIsInARankOrLeftOutOnPurpose(@TempDir Path dataFolder) throws ReflectiveOperationException, IOException {
        BuiltInModules modules = new BuiltInModules(dataFolder);
        CorePermissions.registerAll(modules.permissions());
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            modules.enable(bukkit);
        }
        Set<String> existing = new TreeSet<>();
        modules.permissions().all().forEach(definition -> existing.add(definition.node().value()));
        // The plugin registers these itself.
        List.of("menu.open", "reload", "update.notify", "update.apply").forEach(name -> existing.add("universaladmin." + name));

        Set<String> accountedFor = new TreeSet<>(IN_NO_RANK);
        RankRights.OWNER.stream().filter(right -> !ExtensionRights.isOne(right)).forEach(right -> accountedFor.add(right.value()));
        assertEquals(accountedFor, existing);
    }

    @Test
    void aRankHasEverythingTheOneBelowHas() {
        List<PermissionNode> lower = List.of();
        for (StaffRank rank : StaffRank.values()) {
            assertTrue(rank.rights().containsAll(lower), rank.name());
            assertEquals(Set.copyOf(rank.rights()).size(), rank.rights().size(), rank + " lists something twice");
            lower = rank.rights();
        }
    }

    /** Our docs recommend {@code universaladmin.*} for admins - and no rank may bring another one along. */
    @Test
    void noWildcardAndNoRankMakesSomebodyAnOwner() {
        for (StaffRank rank : StaffRank.values()) {
            assertFalse(rank.node().value().startsWith("universaladmin"), rank.name());
            assertTrue(rank.rights().stream().allMatch(right -> right.value().startsWith("universaladmin.")), rank.name());
        }
    }

    @Test
    void whatStopsOrChangesTheServerIsLeftToTheOwner() {
        for (String name : List.of("settings.manage", "reload", "update.apply", "server.shutdown", "moderation.import")) {
            assertFalse(RankRights.ADMIN.contains(PermissionNode.core(name)), name);
        }
    }
}
