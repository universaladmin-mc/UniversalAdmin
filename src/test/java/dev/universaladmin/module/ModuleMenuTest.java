package dev.universaladmin.module;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.permission.PermissionNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.bukkit.permissions.Permissible;
import org.junit.jupiter.api.Test;

/** Who gets a module's button in the main menu. */
class ModuleMenuTest {

    private static final GuiPageId PAGE = GuiPageId.core("tickets.home");
    private static final PermissionNode VIEW = PermissionNode.of("tickets.view");
    private static final PermissionNode ANSWER = PermissionNode.of("tickets.answer");
    private static final PermissionNode OTHER = PermissionNode.of("tickets.other");

    /** Permissions on a main page that nobody can use on their own, and why. */
    private static final Map<String, String> NEEDS_ANOTHER = Map.ofEntries(
            Map.entry("universaladmin.whitelist.network", "comes on top of the permission for the change"),
            Map.entry("universaladmin.ranks.forget", "acts on the list that needs ranks.view"),
            Map.entry("universaladmin.nick.others", "acts on the list that needs nick.see"),
            Map.entry("universaladmin.schedule.manage", "acts on the list that needs schedule.view"),
            Map.entry("universaladmin.moderation.view", "moderation.use is the permission for this page"),
            Map.entry("universaladmin.moderation.vanish", "the main menu has the switch, too"),
            Map.entry("universaladmin.moderation.godmode", "the main menu has the switch, too"),
            Map.entry("universaladmin.moderation.collision", "the main menu has the switch, too"),
            Map.entry("universaladmin.moderation.staffmode", "the main menu has the switch, too"),
            Map.entry("universaladmin.backups.create", "acts on the player whose list is open"));

    @Test
    void onePermissionOpensAsBefore() {
        ModuleDescriptor tickets = descriptor(builder -> builder.menu(PAGE, VIEW));
        assertEquals(VIEW, tickets.menuPermission());
        assertEquals(List.of(VIEW), tickets.menuPermissions());
        assertTrue(tickets.opensFor(holding(VIEW)));
        assertFalse(tickets.opensFor(holding(ANSWER)));
    }

    @Test
    void noPermissionOpensForEverybody() {
        ModuleDescriptor tickets = descriptor(builder -> builder.menu(PAGE, null));
        assertNull(tickets.menuPermission());
        assertTrue(tickets.opensFor(holding()));
    }

    @Test
    void oneOfSeveralIsEnough() {
        ModuleDescriptor tickets = descriptor(builder -> builder.menuForAnyOf(PAGE, VIEW, ANSWER));
        assertEquals(PAGE, tickets.homePage());
        assertEquals(VIEW, tickets.menuPermission());
        assertTrue(tickets.opensFor(holding(VIEW)));
        assertTrue(tickets.opensFor(holding(ANSWER)));
        assertFalse(tickets.opensFor(holding(OTHER)));
        assertFalse(tickets.opensFor(holding()));
    }

    /** An extension compiled against an older version calls the constructor of that time. */
    @Test
    void theConstructorBefore25StillAsksForItsPermission() {
        ModuleDescriptor tickets = new ModuleDescriptor(ModuleId.core("tickets"), "Tickets", "", Set.of(), "tickets", "tickets",
                null, PAGE, VIEW, 10, null, null);
        assertTrue(tickets.opensFor(holding(VIEW)));
        assertFalse(tickets.opensFor(holding(ANSWER)));
    }

    /**
     * A part of a main page with a permission of its own is reached by whoever
     * holds only that one. Read from the source of each page, so that the next
     * part somebody adds is looked at, too.
     */
    @Test
    void everyPartOfAMainPageOpensIt() throws IOException, ReflectiveOperationException {
        Map<String, String> pages = pagesById();
        int looked = 0;
        for (Module module : BuiltInModules.all()) {
            ModuleDescriptor descriptor = module.descriptor();
            if (descriptor.homePage() == null) {
                continue;
            }
            String source = pages.get(descriptor.homePage().key().name());
            assertTrue(source != null, "No page found for " + descriptor.homePage());
            Set<String> locked = new TreeSet<>();
            for (String node : permissionsIn(source)) {
                if (!NEEDS_ANOTHER.containsKey(node) && !descriptor.opensFor(holding(PermissionNode.of(node)))) {
                    locked.add(node);
                }
            }
            assertEquals(Set.of(), locked, "Parts of " + descriptor.homePage() + " that nobody reaches with only their permission");
            looked++;
        }
        assertTrue(looked >= 12, "Only " + looked + " pages");
    }

    /** Whoever may only read, or only use one part, of the chat protection. */
    @Test
    void theChatPageOpensForItsParts() throws IOException, ReflectiveOperationException {
        ModuleDescriptor chat = BuiltInModules.all().stream().map(Module::descriptor)
                .filter(descriptor -> descriptor.id().equals(ModuleId.core("chat"))).findFirst().orElseThrow();
        for (String part : List.of("chat.manage", "chat.staff", "chat.protection.view", "chat.protection.manage", "chat.protection.violations")) {
            assertTrue(chat.opensFor(holding(PermissionNode.core(part))), part);
        }
        assertFalse(chat.opensFor(holding(PermissionNode.core("chat.bypass"))));
    }

    private static Map<String, String> pagesById() throws IOException {
        Pattern id = Pattern.compile("GuiPageId ID = GuiPageId\\.core\\(\"([^\"]+)\"\\)");
        try (Stream<Path> tree = Files.walk(Path.of("src/main/java/dev/universaladmin/modules"))) {
            return tree.filter(file -> file.toString().endsWith(".java")).map(ModuleMenuTest::read)
                    .map(source -> Map.entry(id.matcher(source), source)).filter(found -> found.getKey().find())
                    .collect(Collectors.toMap(found -> found.getKey().group(1), Map.Entry::getValue, (first, second) -> first));
        }
    }

    /** Every {@code SomethingPermissions.NODE} the page names. */
    private static Set<String> permissionsIn(String source) throws ReflectiveOperationException {
        Set<String> nodes = new TreeSet<>();
        Matcher used = Pattern.compile("\\b(\\w+Permissions)\\.([A-Z_]+)\\b").matcher(source);
        while (used.find()) {
            Matcher where = Pattern.compile("import (dev\\.universaladmin\\.[\\w.]+\\." + used.group(1) + ");").matcher(source);
            assertTrue(where.find(), used.group());
            nodes.add(((PermissionNode) Class.forName(where.group(1)).getField(used.group(2)).get(null)).value());
        }
        return nodes;
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ModuleDescriptor descriptor(UnaryOperator<ModuleDescriptor.Builder> menu) {
        return menu.apply(ModuleDescriptor.builder(ModuleId.core("tickets"), "Tickets")).build();
    }

    private static Permissible holding(PermissionNode... nodes) {
        Permissible viewer = mock(Permissible.class);
        for (PermissionNode node : nodes) {
            when(viewer.hasPermission(node.value())).thenReturn(true);
        }
        return viewer;
    }
}
