package dev.universaladmin.modules.auditlog.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.audit.AuditQuery;
import dev.universaladmin.core.PlayerDirectory;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.module.ModuleRegistry;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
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
    void vanishedStaffAreNotOffered() {
        Player viewer = mock(Player.class);
        Player visible = mock(Player.class);
        Player vanished = mock(Player.class);
        when(viewer.canSee(visible)).thenReturn(true);

        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(visible, vanished));

            assertEquals(List.of(visible), AuditLogFilterPage.onlinePlayers(viewer));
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

    @Test
    void theDaysBeginAtMidnightWhereTheServerIs() {
        ZonedDateTime now = ZonedDateTime.parse("2027-03-10T00:30:00+01:00[Europe/Berlin]");

        AuditQuery yesterday = AuditLogFilter.NONE.during(AuditLogFilter.Period.YESTERDAY).query(36, now);
        assertEquals(Instant.parse("2027-03-08T23:00:00Z"), yesterday.from());
        assertEquals(Instant.parse("2027-03-09T22:59:59.999Z"), yesterday.to());

        AuditQuery today = AuditLogFilter.NONE.during(AuditLogFilter.Period.TODAY).query(36, now);
        assertEquals(Instant.parse("2027-03-09T23:00:00Z"), today.from());
        assertNull(today.to());
        assertEquals(now.toInstant().minus(Duration.ofDays(7)), AuditLogFilter.NONE.during(AuditLogFilter.Period.WEEK).query(36, now).from());
    }

    /** The button that opens the filter says what is set, in the reader's language. */
    @Test
    void theFilterIsOneSentence() {
        ModuleRegistry registry = mock(ModuleRegistry.class);
        when(registry.all()).thenReturn(List.of());
        AuditLogFilter filter = AuditLogFilter.NONE.by(new PlayerRef(UUID.randomUUID(), "Sarah_K")).about(new PlayerRef(UUID.randomUUID(), "Ben"))
                .during(AuditLogFilter.Period.YESTERDAY).onlyFailures(true);

        assertEquals("von Sarah_K, an Ben, gestern, nur Fehlgeschlagenes", AuditFilterTexts.summary(RealMessages.load("de_DE"), registry, filter));
        assertEquals("by Sarah_K, to Ben, yesterday, only what failed", AuditFilterTexts.summary(RealMessages.load("en_US"), registry, filter));
        assertTrue(filter.active());
        assertTrue(!AuditLogFilter.NONE.active());
    }

    @SuppressWarnings("unchecked")
    private void register(String module, boolean audited) {
        Action<String, String> action = mock(Action.class);
        when(action.id()).thenReturn(ActionId.of(module, "do-it"));
        ActionDefinition.Builder<String, String> builder = ActionDefinition.builder(action).module(module);
        actions.register(audited ? builder.build() : builder.notAudited().build());
    }
}
