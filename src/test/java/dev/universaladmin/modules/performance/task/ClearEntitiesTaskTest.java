package dev.universaladmin.modules.performance.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.performance.EntityClearFilter.Lasting;
import dev.universaladmin.modules.performance.action.ClearEntitiesInput;
import dev.universaladmin.modules.performance.task.ClearEntitiesTask.Group;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.schedule.RecordedStart;
import dev.universaladmin.schedule.TaskOptions;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;
import org.bukkit.entity.EntityType;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class ClearEntitiesTaskTest {

    private final MessageService messages = RealMessages.load("en_US");
    private final ClearEntitiesTask task = new ClearEntitiesTask(messages, mock(Plugin.class),
            mock(NotificationService.class), Logger.getLogger("test"));

    /** Nobody looks before a scheduled clean-up: what does not come back by itself must not be in any group. */
    @ParameterizedTest
    @EnumSource(Group.class)
    void neverTakesWhatDoesNotComeBack(Group group) {
        for (EntityType kept : Set.of(EntityType.PLAYER, EntityType.COW, EntityType.VILLAGER, EntityType.HORSE, EntityType.CHEST_MINECART,
                EntityType.OAK_BOAT, EntityType.ARMOR_STAND, EntityType.ITEM_FRAME, EntityType.TEXT_DISPLAY, EntityType.INTERACTION,
                EntityType.TRIDENT, EntityType.WITHER, EntityType.ENDER_DRAGON, EntityType.SHULKER, EntityType.ELDER_GUARDIAN,
                EntityType.ZOMBIE_VILLAGER)) {
            assertFalse(group.types().contains(kept), group + " takes " + kept);
        }
    }

    @Test
    void theGroupsHoldWhatTheySay() {
        assertEquals(Set.of(EntityType.ITEM), Group.ITEMS.types());
        assertTrue(Group.HOSTILE.types().containsAll(Set.of(EntityType.ZOMBIE, EntityType.CREEPER, EntityType.SLIME, EntityType.PHANTOM)));
        assertTrue(Group.BOTH.types().containsAll(Set.of(EntityType.ZOMBIE, EntityType.ITEM, EntityType.EXPERIENCE_ORB, EntityType.ARROW)));
    }

    @Test
    void removesWithTheActionOfThisModule() {
        RecordedStart start = new RecordedStart(TaskOptions.NONE.with("group", "items").with("world", "nether"), Duration.ZERO);
        start.answer = ActionResult.success(7);

        assertEquals("7 removed", task.start(start).outcome().join().text(messages));
        assertEquals(List.of(new ClearEntitiesInput(Set.of(EntityType.ITEM), "nether", Lasting.KEEP)), start.inputs);
    }

    @Test
    void monstersThatPickedSomethingUpGoOnlyIfAskedFor() {
        TaskOptions monsters = task.usual().with("group", "hostile");
        assertEquals(1, task.details(monsters).size(), "the warning");

        TaskOptions all = monsters.with("keep_holders", false);
        RecordedStart start = new RecordedStart(all, Duration.ZERO);
        start.answer = ActionResult.success(7);
        task.start(start).outcome().join();

        assertEquals(List.of(new ClearEntitiesInput(Group.HOSTILE.types(), null, Lasting.REMOVE_HOLDERS)), start.inputs);
        assertEquals(2, task.details(all).size());
        assertEquals(1, task.details(all.with("group", "items")).size(), "items hold nothing");
    }

    /** Edited in the database, or written by another version: the smallest group, and no endless warning. */
    @Test
    void whatItDoesNotKnowIsHarmless() {
        TaskOptions odd = TaskOptions.NONE.with("group", "players").with("warn_seconds", 999_999);

        assertEquals(Group.ITEMS, Group.of(odd));
        assertEquals(Duration.ofMinutes(5), task.lead(odd));
        assertEquals("Remove dropped items (all worlds)", task.summary(odd));
    }
}
