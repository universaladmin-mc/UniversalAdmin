package dev.universaladmin.modules.reports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.modules.reports.ReportService.HandedOver;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.notification.Notification;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class HandlerNoticesTest {

    private static final UUID MOD = UUID.randomUUID();
    private static final UUID ALEX = UUID.randomUUID();
    private static final UUID KIM = UUID.randomUUID();

    private final NickedPlayer server = new NickedPlayer();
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

    @AfterEach
    void close() {
        server.close();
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

    /** On every server: the name behind the nick is on record, and not for everybody. */
    @Test
    void aNickedPlayerIsNotNamedToWhoeverMayNotKnow() {
        Report report = Report.open(UUID.randomUUID(), "Paula", server.id, NickedPlayer.REAL, "griefing", null, null, null, null, null, Instant.now())
                .withId(9).claim(ALEX, "Alex", Instant.now());
        ArgumentCaptor<Notification> notice = ArgumentCaptor.forClass(Notification.class);

        notices.handedOver(new HandedOver(report, MOD, KIM, "Kim"));

        for (NotificationService where : List.of(here, there)) {
            verify(where).notifyPlayer(eq(MOD), notice.capture());
            assertEquals("reports.notify.taken-over 9 Thistle Alex", notice.getValue().personal().apply(server.aide));
            assertEquals("reports.notify.taken-over 9 Juniper_V Alex", notice.getValue().personal().apply(server.lead));
        }
    }

    private HandlerNotices notices(NotificationService notifications, NetworkService network) {
        return new HandlerNotices(notifications, (key, args) -> key.value() + " " + Arrays.stream(args).map(String::valueOf).collect(Collectors.joining(" ")), scheduler, network);
    }
}
