package dev.universaladmin.notification;

import static dev.universaladmin.core.NickedPlayer.NICK;
import static dev.universaladmin.core.NickedPlayer.REAL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.permission.PermissionNode;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class InGameNotificationServiceTest {

    private final NickedPlayer server = new NickedPlayer();

    @AfterEach
    void close() {
        server.close();
    }

    @Test
    void everybodyReadsTheNameTheyMayKnow() {
        server.bukkit.when(Bukkit::getConsoleSender).thenReturn(mock(ConsoleCommandSender.class));
        when(server.aide.hasPermission(PermissionNode.of("test.alerts").value())).thenReturn(true);
        when(server.lead.hasPermission(anyString())).thenReturn(true);

        Notification notification = Notification.personal(reader -> PlayerNames.shownTo(reader, server.id, REAL) + " was here");
        new InGameNotificationService(null, RealMessages.load("en_US"), null).notifyStaff(PermissionNode.of("test.alerts"), notification);

        assertEquals(NICK + " was here", readBy(server.aide));
        assertEquals(REAL + " was here", readBy(server.lead));
        assertEquals(REAL + " was here", notification.message(), "for the console and the log");
    }

    private static String readBy(Player player) {
        ArgumentCaptor<Component> message = ArgumentCaptor.forClass(Component.class);
        verify(player).sendMessage(message.capture());
        return PlainTextComponentSerializer.plainText().serialize(message.getValue());
    }
}
