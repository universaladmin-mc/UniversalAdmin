package dev.universaladmin.modules.reports;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import dev.universaladmin.modules.reports.ReportService.HandedOver;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HandlerNoticesTest {

    private static final UUID MOD = UUID.randomUUID();
    private static final UUID ALEX = UUID.randomUUID();
    private static final UUID KIM = UUID.randomUUID();

    private final TaskScheduler scheduler = mock(TaskScheduler.class);
    private final NotificationService here = mock(NotificationService.class);
    private final NotificationService there = mock(NotificationService.class);
    private final HandlerNotices notices;

    HandlerNoticesTest() {
        doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return null;
        }).when(scheduler).runOnMainThread(any());
        HandlerNotices onTheOtherServer = notices(there, mock(NetworkService.class));
        NetworkService network = mock(NetworkService.class);
        doAnswer(call -> {
            NetworkMessage message = mock(NetworkMessage.class);
            when(message.get(any(), any())).thenAnswer(
                    get -> call.<Map<String, String>>getArgument(1).getOrDefault(get.<String>getArgument(0), get.getArgument(1)));
            onTheOtherServer.onNetworkMessage(message);
            return null;
        }).when(network).publish(eq(HandlerNotices.NETWORK_TOPIC), anyMap());
        notices = notices(here, network);
    }

    @Test
    void whoeverLosesAReportHearsOfItOnEveryServer() {
        notices.handedOver(new HandedOver(ReportQueueTest.report(9, 0, ALEX), MOD, ALEX, "Alex"));

        verify(here).notifyPlayer(eq(MOD), any());
        verify(there).notifyPlayer(eq(MOD), any());
        verifyNoMoreInteractions(here, there);
    }

    /** Kim gives Mod's report to Alex: both have not done it themselves. */
    @Test
    void whoeverGivesItAwayIsNotTold() {
        notices.handedOver(new HandedOver(ReportQueueTest.report(9, 0, ALEX), MOD, KIM, "Kim"));

        verify(here).notifyPlayer(eq(MOD), any());
        verify(here).notifyPlayer(eq(ALEX), any());
        verifyNoMoreInteractions(here);
    }

    private HandlerNotices notices(NotificationService notifications, NetworkService network) {
        return new HandlerNotices(notifications, (key, args) -> key.value(), scheduler, network);
    }
}
