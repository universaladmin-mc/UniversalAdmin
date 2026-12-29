package dev.universaladmin.modules.auditlog.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.core.PlayerDirectory;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.module.ModuleRegistry;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** What the audit log can be filtered by. */
class AuditLogFilterTest {

    private final ActionRegistry actions = new ActionRegistry();

    @Test
    void everyModuleThatWritesEntriesIsOffered() {
        register("tickets", true);
        register("quiet", false);

        List<String> modules = AuditModules.all(actions);

        assertTrue(modules.containsAll(List.of("players", "moderation", "reports", "chat", "nick", "network", "tickets")), modules.toString());
        assertEquals(modules.stream().distinct().toList(), modules);
        assertTrue(!modules.contains("quiet"), modules.toString());
    }

    @Test
    void modulesHaveTheNamesOfTheMainMenu() {
        MessageService german = RealMessages.load("de_DE");
        ModuleRegistry registry = mock(ModuleRegistry.class);
        when(registry.all()).thenReturn(List.of());

        for (String module : AuditModules.all(actions)) {
            String name = PlainTextComponentSerializer.plainText().serialize(AuditModules.name(german, registry, module));
            assertTrue(!name.equals(module) && !name.contains("<"), module + " is called " + name);
        }
        assertEquals("tickets", PlainTextComponentSerializer.plainText().serialize(AuditModules.name(german, registry, "tickets")));
    }

    @Test
    void vanishedStaffAreNotOfferedAsActors() {
        Player viewer = mock(Player.class);
        Player visible = mock(Player.class);
        Player vanished = mock(Player.class);
        when(viewer.canSee(visible)).thenReturn(true);

        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(visible, vanished));

            assertEquals(List.of(visible), AuditLogFilterPage.onlineActors(viewer));
        }
    }

    @Test
    void anActorOnlyKnownFromAnotherServerIsFound() {
        PlayerRef notch = new PlayerRef(UUID.randomUUID(), "Notch");
        PlayerDirectory directory = mock(PlayerDirectory.class);
        when(directory.findByName(any())).thenReturn(CompletableFuture.completedFuture(Optional.of(notch)));
        ServiceRegistry services = mock(ServiceRegistry.class);
        when(services.get(PlayerDirectory.class)).thenReturn(Optional.of(directory));

        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            assertEquals(Optional.of(notch), AuditLogFilterPage.find(services, "notch").join());
            assertEquals(Optional.empty(), AuditLogFilterPage.find(services, "").join());
        }
    }

    @SuppressWarnings("unchecked")
    private void register(String module, boolean audited) {
        Action<String, String> action = mock(Action.class);
        when(action.id()).thenReturn(ActionId.of(module, "do-it"));
        ActionDefinition.Builder<String, String> builder = ActionDefinition.builder(action).module(module);
        actions.register(audited ? builder.build() : builder.notAudited().build());
    }
}
