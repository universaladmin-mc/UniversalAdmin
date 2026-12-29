package dev.universaladmin.bootstrap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import dev.universaladmin.permission.PermissionDefault;
import dev.universaladmin.permission.PermissionDefinition;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.permission.PermissionRegistry;
import java.util.Map;
import java.util.Set;
import org.bukkit.permissions.Permission;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class BukkitPermissionSyncTest {

    /** Who could change the chat protection before there was a permission for looking at it can still look at it. */
    @Test
    void whatAPermissionIncludesComesWithIt() {
        PermissionRegistry registry = new PermissionRegistry();
        registry.register(new PermissionDefinition(PermissionNode.of("universaladmin.test.manage"), "Manage", PermissionDefault.OP,
                Set.of(PermissionNode.of("universaladmin.test.view"))));
        PluginManager bukkit = mock(PluginManager.class);

        new BukkitPermissionSync(bukkit, registry).sync();

        ArgumentCaptor<Permission> added = ArgumentCaptor.forClass(Permission.class);
        verify(bukkit).addPermission(added.capture());
        assertEquals("universaladmin.test.manage", added.getValue().getName());
        assertEquals(Map.of("universaladmin.test.view", true), added.getValue().getChildren());
    }
}
