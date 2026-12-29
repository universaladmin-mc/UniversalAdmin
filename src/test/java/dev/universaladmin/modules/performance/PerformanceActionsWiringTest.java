package dev.universaladmin.modules.performance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.action.Source;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.performance.action.ClearEntitiesAction;
import dev.universaladmin.modules.performance.action.ClearEntitiesInput;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.settings.SettingsService;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/**
 * Regression coverage for the {@code core:performance.clear-entities} audit
 * metadata crash: {@code entityTypes} used to be put into {@link
 * AuditDetails} metadata as a raw {@code List}, which {@code MetadataJson}
 * (only String/Number/Boolean/null allowed) rejected at save time, silently
 * dropping the audit entry for every entity-clear run (see
 * {@code MetadataJsonTest} for the codec's own contract). Exercises {@link
 * PerformanceModule#registerActions} directly, the same "no live server
 * needed" pattern {@code ModerationActionsWiringTest} established - every
 * dependency below is only ever stored, never invoked.
 */
class PerformanceActionsWiringTest {

    private static final Logger NOOP_LOGGER = Logger.getLogger("PerformanceActionsWiringTest");

    @Test
    void clearEntitiesAuditMetadataNeverContainsAListValue() {
        ActionRegistry registry = new ActionRegistry();
        PerformanceModule.registerActions(registry, null, null, NOOP_LOGGER, () -> { });

        ActionDefinition<ClearEntitiesInput, Integer> definition =
                registry.<ClearEntitiesInput, Integer>get(ClearEntitiesAction.ID).orElseThrow();
        ClearEntitiesInput input = new ClearEntitiesInput(Set.of(EntityType.ZOMBIE, EntityType.SKELETON), null);
        AuditDetails details = definition.auditDetails().apply(input, ActionResult.success(2));

        Object typesValue = details.metadata().get("types");
        assertInstanceOf(String.class, typesValue, "metadata values must be String/Number/Boolean/null - see MetadataJson.encodeValue");
        assertTrue(((String) typesValue).contains("ZOMBIE"));
    }

    @Test
    void clearingEverythingFitsTheAuditTable() {
        // 140 type names are longer than audit_log.summary (1024) - a database that checks lengths refused the entry.
        ActionRegistry registry = new ActionRegistry();
        PerformanceModule.registerActions(registry, null, null, NOOP_LOGGER, () -> { });
        ActionDefinition<ClearEntitiesInput, Integer> definition =
                registry.<ClearEntitiesInput, Integer>get(ClearEntitiesAction.ID).orElseThrow();
        ClearEntitiesInput input = new ClearEntitiesInput(EntityClearFilter.everything(), null);

        assertEquals("Cleared entities (all) in all worlds", definition.auditSummary().apply(input));
        assertEquals(List.of("text:performance.audit.all-types", "text:performance.audit.all-worlds"), definition.auditArgs().apply(input));
        assertEquals("Cleared entities (animals) in all worlds",
                definition.auditSummary().apply(new ClearEntitiesInput(EntityGroup.ANIMALS.types(), null)));
        assertEquals(List.of("text:performance.audit.group.animals", "world"),
                definition.auditArgs().apply(new ClearEntitiesInput(EntityGroup.ANIMALS.types(), "world")));
        assertEquals(List.of("zombie", "world"),
                definition.auditArgs().apply(new ClearEntitiesInput(Set.of(EntityType.ZOMBIE), "world")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void theAnswerNamesWhatWasRemovedAndTheCountsAreTakenAgain() {
        Entity zombie = mock(Entity.class);
        when(zombie.getType()).thenReturn(EntityType.ZOMBIE);
        World world = mock(World.class);
        when(world.getEntities()).thenReturn(List.of(zombie));
        SettingsService settings = mock(SettingsService.class);
        when(settings.get(PerformanceSettings.ENTITY_CLEAR_PROTECTED_TYPES)).thenReturn(List.of("VILLAGER"));
        AtomicInteger sampled = new AtomicInteger();
        ClearEntitiesAction action = new ClearEntitiesAction(new ImmediateScheduler(), settings, NOOP_LOGGER, sampled::incrementAndGet);

        ActionResult.Success<Integer> cleared;
        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getWorlds).thenReturn(List.of(world));
            cleared = assertInstanceOf(ActionResult.Success.class, action.execute(new ActionContext(Actor.console(), Source.COMMAND),
                    new ClearEntitiesInput(EntityClearFilter.everything(), null)).join());
        }

        verify(zombie).remove();
        assertEquals(1, cleared.value());
        assertEquals(MessageService.markup("<lang:entity.minecraft.zombie>"), cleared.messageArgs().get(1));
        assertEquals(1, sampled.get());
    }
}
