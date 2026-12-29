package dev.universaladmin.module;

import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.permission.PermissionNode;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.bukkit.permissions.Permissible;

/**
 * Static metadata about a {@link Module} - everything knowable about it
 * without running any of its lifecycle methods. {@link ModuleRegistry} and
 * {@code ModuleManager} use this to enforce unique IDs, order modules by
 * {@link #dependencies()}, and (later) render a module list in a GUI/status
 * page without instantiating services.
 *
 * @param id                 unique, namespaced identifier
 * @param displayName        human-readable name shown in GUI/commands, e.g. "Players"
 * @param description        one-line summary of what the module does
 * @param dependencies        other modules that must be {@code ENABLED} before this one can enable
 * @param settingsNamespace   reserved key under which the future Settings module stores this module's config
 * @param permissionNamespace convention: this module's nodes are expected to live under {@code universaladmin.<permissionNamespace>.*}
 * @param icon                the icon shown for this module in the {@code /admin} main menu; {@code null} for a generic one
 * @param homePage            the page the main-menu button opens; {@code null} if the module has no main-menu entry
 * @param menuPermission      required to see the main-menu button; {@code null} if anyone with menu access may;
 *                            the first of {@code menuPermissions} if one of several is enough
 * @param menuOrder           position in the main menu, ascending - built-ins use multiples of 10 below 1000
 * @param menuGroup           the main-menu row the button sits in ({@code @since 1.7})
 * @param color               the module's accent - the header of its pages ({@code @since 1.7})
 * @param menuPermissions     one of these is enough to see the main-menu button; empty if anyone with menu access may
 *                            ({@code @since 2.5})
 */
public record ModuleDescriptor(
        ModuleId id,
        String displayName,
        String description,
        Set<ModuleId> dependencies,
        String settingsNamespace,
        String permissionNamespace,
        GuiIcon icon,
        GuiPageId homePage,
        PermissionNode menuPermission,
        int menuOrder,
        MenuGroup menuGroup,
        GuiGlass color,
        List<PermissionNode> menuPermissions) {

    public ModuleDescriptor {
        dependencies = Set.copyOf(dependencies);
        menuGroup = menuGroup == null ? MenuGroup.SYSTEM : menuGroup;
        color = color == null ? GuiGlass.GRAY : color;
        if (menuPermissions == null || menuPermissions.isEmpty()) {
            menuPermissions = menuPermission == null ? List.of() : List.of(menuPermission);
        }
        menuPermissions = List.copyOf(menuPermissions);
        menuPermission = menuPermissions.isEmpty() ? null : menuPermissions.getFirst();
    }

    /** The shape before 2.5 - with one permission for the main-menu button. */
    public ModuleDescriptor(ModuleId id, String displayName, String description, Set<ModuleId> dependencies,
            String settingsNamespace, String permissionNamespace, GuiIcon icon, GuiPageId homePage,
            PermissionNode menuPermission, int menuOrder, MenuGroup menuGroup, GuiGlass color) {
        this(id, displayName, description, dependencies, settingsNamespace, permissionNamespace, icon, homePage,
                menuPermission, menuOrder, menuGroup, color, List.of());
    }

    /** The shape before 1.7 - in the {@link MenuGroup#SYSTEM} row, with a grey accent. */
    public ModuleDescriptor(ModuleId id, String displayName, String description, Set<ModuleId> dependencies,
            String settingsNamespace, String permissionNamespace, GuiIcon icon, GuiPageId homePage,
            PermissionNode menuPermission, int menuOrder) {
        this(id, displayName, description, dependencies, settingsNamespace, permissionNamespace, icon, homePage,
                menuPermission, menuOrder, MenuGroup.SYSTEM, GuiGlass.GRAY);
    }

    /**
     * Whether {@code viewer} gets the module's button in the main menu: they
     * hold one of the {@link #menuPermissions()}, or there are none.
     *
     * @since 2.5
     */
    public boolean opensFor(Permissible viewer) {
        return menuPermissions.isEmpty() || menuPermissions.stream().anyMatch(node -> viewer.hasPermission(node.value()));
    }

    public static Builder builder(ModuleId id, String displayName) {
        return new Builder(id, displayName);
    }

    /**
     * Builds a {@link ModuleDescriptor}. Not a general-purpose framework -
     * just a readable way to construct a record with several optional
     * fields; every built-in module uses one in its constructor.
     */
    public static final class Builder {

        private final ModuleId id;
        private final String displayName;
        private String description = "";
        private final Set<ModuleId> dependencies = new LinkedHashSet<>();
        private String settingsNamespace;
        private String permissionNamespace;
        private GuiIcon icon;
        private GuiPageId homePage;
        private List<PermissionNode> menuPermissions = List.of();
        private int menuOrder = 1000;
        private MenuGroup menuGroup = MenuGroup.SYSTEM;
        private GuiGlass color = GuiGlass.GRAY;

        private Builder(ModuleId id, String displayName) {
            this.id = id;
            this.displayName = displayName;
            // Sensible default for built-in modules: the bare module name
            // (e.g. "players"), matching the existing PermissionNode.core(...)
            // convention. Override explicitly if a module needs to differ.
            this.settingsNamespace = id.key().name();
            this.permissionNamespace = id.key().name();
        }

        public Builder description(String description) {
            this.description = description;
            return this;
        }

        public Builder dependsOn(ModuleId... moduleIds) {
            dependencies.addAll(List.of(moduleIds));
            return this;
        }

        public Builder settingsNamespace(String settingsNamespace) {
            this.settingsNamespace = settingsNamespace;
            return this;
        }

        public Builder permissionNamespace(String permissionNamespace) {
            this.permissionNamespace = permissionNamespace;
            return this;
        }

        public Builder icon(GuiIcon icon) {
            this.icon = icon;
            return this;
        }

        /**
         * Gives the module a button in the {@code /admin} main menu that
         * opens {@code homePage} (registered by the module itself in
         * {@code onEnable}), visible to holders of {@code permission}.
         */
        public Builder menu(GuiPageId homePage, PermissionNode permission) {
            this.homePage = homePage;
            this.menuPermissions = permission == null ? List.of() : List.of(permission);
            return this;
        }

        /**
         * Like {@link #menu}, for a page whose parts have permissions of
         * their own: whoever holds one of them gets the button. The page
         * shows each viewer only the parts they may use.
         *
         * @since 2.5
         */
        public Builder menuForAnyOf(GuiPageId homePage, PermissionNode first, PermissionNode... others) {
            this.homePage = homePage;
            this.menuPermissions = Stream.concat(Stream.of(first), Stream.of(others)).toList();
            return this;
        }

        public Builder menuOrder(int menuOrder) {
            this.menuOrder = menuOrder;
            return this;
        }

        /** @since 1.7 */
        public Builder menuGroup(MenuGroup menuGroup) {
            this.menuGroup = menuGroup;
            return this;
        }

        /** The module's accent colour - the header of its pages. @since 1.7 */
        public Builder color(GuiGlass color) {
            this.color = color;
            return this;
        }

        public ModuleDescriptor build() {
            return new ModuleDescriptor(id, displayName, description, dependencies, settingsNamespace,
                    permissionNamespace, icon, homePage, null, menuOrder, menuGroup, color, menuPermissions);
        }
    }
}
