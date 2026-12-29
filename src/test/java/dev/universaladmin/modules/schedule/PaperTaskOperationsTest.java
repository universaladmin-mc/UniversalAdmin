package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.module.ModuleResources;
import dev.universaladmin.modules.server.ServerLifecycleService;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;
import org.bukkit.entity.EntityType;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;

class PaperTaskOperationsTest {

    /** Nobody looks before a scheduled clean-up: what does not come back by itself must not be in any group. */
    @ParameterizedTest
    @EnumSource(TaskAction.EntityGroup.class)
    void aCleanUpNeverTakesWhatDoesNotComeBack(TaskAction.EntityGroup group) {
        Set<EntityType> types = PaperTaskOperations.types(group);

        for (EntityType kept : Set.of(EntityType.PLAYER, EntityType.COW, EntityType.VILLAGER, EntityType.HORSE, EntityType.CHEST_MINECART,
                EntityType.OAK_BOAT, EntityType.ARMOR_STAND, EntityType.ITEM_FRAME, EntityType.TEXT_DISPLAY, EntityType.INTERACTION,
                EntityType.TRIDENT, EntityType.WITHER, EntityType.ENDER_DRAGON, EntityType.SHULKER, EntityType.ELDER_GUARDIAN)) {
            assertFalse(types.contains(kept), group + " takes " + kept);
        }
    }

    @Test
    void theGroupsHoldWhatTheySay() {
        assertEquals(Set.of(EntityType.ITEM), PaperTaskOperations.types(TaskAction.EntityGroup.ITEMS));
        assertTrue(PaperTaskOperations.types(TaskAction.EntityGroup.HOSTILE)
                .containsAll(Set.of(EntityType.ZOMBIE, EntityType.CREEPER, EntityType.SLIME, EntityType.PHANTOM)));
        assertTrue(PaperTaskOperations.types(TaskAction.EntityGroup.BOTH)
                .containsAll(Set.of(EntityType.ZOMBIE, EntityType.ITEM, EntityType.EXPERIENCE_ORB, EntityType.ARROW)));
    }

    /** The countdown of a one-minute warning begins a moment after the mark - staff must still get the buttons. */
    @Test
    void staffHearOfARestartAMinuteAheadOnce() {
        NotificationService notifications = mock(NotificationService.class);
        ServerLifecycleService.CountdownListener countdown = restart(notifications, Duration.ofMillis(59_900), List.of(60, 30, 10));

        countdown.warned(60);
        countdown.warned(30);

        verify(notifications, times(1)).notifyStaff(eq(SchedulePermissions.MANAGE), any());
    }

    @Test
    void staffHearOfEveryWarningThatLeavesTimeToReact() {
        NotificationService notifications = mock(NotificationService.class);
        ServerLifecycleService.CountdownListener countdown = restart(notifications, Duration.ofMillis(899_900), List.of(900, 300, 60, 10));

        countdown.warned(900);
        countdown.warned(300);
        countdown.warned(60);
        countdown.warned(10);

        verify(notifications, times(3)).notifyStaff(eq(SchedulePermissions.MANAGE), any());
    }

    private static ServerLifecycleService.CountdownListener restart(NotificationService notifications, Duration remaining, List<Integer> warnings) {
        ServerLifecycleService lifecycle = mock(ServerLifecycleService.class);
        when(lifecycle.schedule(any(), any(), any(), any(), any())).thenReturn(true);
        ServiceRegistry services = mock(ServiceRegistry.class);
        when(services.get(ServerLifecycleService.class)).thenReturn(Optional.of(lifecycle));
        MessageService messages = mock(MessageService.class);
        PaperTaskOperations operations = new PaperTaskOperations(mock(Plugin.class), mock(ModuleResources.class), services,
                mock(ActionExecutor.class), notifications, messages, new ScheduleTexts(messages, () -> "en_US"), mock(SettingsService.class),
                mock(TaskScheduler.class), Clock.systemUTC(), () -> ZoneOffset.UTC, Logger.getLogger("test"));
        ScheduledTask task = new ScheduledTask(1, "Restart", null, true, new SchedulePlan.Every(60),
                new TaskAction.Shutdown(true, warnings), "Admin", Instant.EPOCH, Instant.EPOCH);

        operations.start(task, 0, remaining, outcome -> { });

        ArgumentCaptor<ServerLifecycleService.CountdownListener> listener = ArgumentCaptor.forClass(ServerLifecycleService.CountdownListener.class);
        verify(lifecycle).schedule(eq(ServerLifecycleService.PendingAction.RESTART), eq("Restart"), eq(remaining), eq(warnings), listener.capture());
        return listener.getValue();
    }
}
