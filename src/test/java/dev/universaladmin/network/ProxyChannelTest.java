package dev.universaladmin.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import dev.universaladmin.core.NickedPlayer;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ProxyChannelTest {

    /** By the nick the proxy finds nobody, and whoever is banned would be on the lobby a second later. */
    @Test
    void theProxyIsToldTheNameItKnows() throws IOException {
        try (NickedPlayer server = new NickedPlayer()) {
            new ProxyChannel(mock(Plugin.class, RETURNS_DEEP_STUBS), Logger.getAnonymousLogger()).kick(server.player, Component.text("out"));

            ArgumentCaptor<byte[]> sent = ArgumentCaptor.forClass(byte[].class);
            verify(server.player).sendPluginMessage(any(), eq(ProxyChannel.CHANNEL), sent.capture());
            DataInputStream message = new DataInputStream(new ByteArrayInputStream(sent.getValue()));
            assertEquals("KickPlayerRaw", message.readUTF());
            assertEquals(NickedPlayer.REAL, message.readUTF());
        }
    }
}
