package dev.universaladmin.modules.chat.action;

import static dev.universaladmin.core.NickedPlayer.NICK;
import static dev.universaladmin.core.NickedPlayer.REAL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.chat.StaffChat;
import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.chat.ChatPermissions;
import dev.universaladmin.modules.chat.ChatSettings;
import dev.universaladmin.modules.chat.StaffChatHub;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.settings.SettingsService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** By what name staff read somebody nicked in the staff chat. */
class StaffMessageTest {

    private final NickedPlayer server = new NickedPlayer();
    private final SettingsService settings = mock(SettingsService.class);
    private final NetworkService network = mock(NetworkService.class);
    private final StaffChatHub hub = mock(StaffChatHub.class);
    private final ChatActions.StaffMessage action = new ChatActions.StaffMessage(RealMessages.load("en_US"), settings,
            new ImmediateScheduler(), Logger.getAnonymousLogger(), network, hub);
    private final List<String> aide = heardBy(server.aide);
    private final List<String> lead = heardBy(server.lead);
    private final List<String> self = heardBy(server.player);

    @BeforeEach
    void quietConsole() {
        when(settings.get(ChatSettings.STAFF_CHAT_CONSOLE)).thenReturn(false);
    }

    @AfterEach
    void close() {
        server.close();
    }

    private static List<String> heardBy(Player staff) {
        when(staff.hasPermission(ChatPermissions.STAFF_CHAT.value())).thenReturn(true);
        List<String> heard = new ArrayList<>();
        doAnswer(call -> heard.add(PlainTextComponentSerializer.plainText().serialize(call.getArgument(0))))
                .when(staff).sendMessage(any(Component.class));
        return heard;
    }

    @Test
    void whoMayNotLookBehindNicksReadsTheNick() {
        Actor actor = Actor.player(server.id, REAL, node -> false);

        action.execute(new ActionContext(actor, Source.COMMAND), "hello").join();

        assertEquals(List.of("[Staff] " + NICK + ": hello"), aide);
        assertEquals(List.of("[Staff] " + REAL + ": hello"), lead);
        assertEquals(List.of("[Staff] " + REAL + ": hello"), self);
        verify(network).publish(ChatActions.StaffMessage.NETWORK_TOPIC,
                Map.of("sender", REAL, "player", server.id.toString(), "message", "hello"));
        verify(hub).fire(new StaffChat.Message(REAL, "hello", null, null));
    }

    @Test
    void theSameForWhatComesFromAnotherServer() {
        action.deliver(REAL, server.id, "hello", "survival", null);
        assertEquals(List.of("[Staff] [survival] " + NICK + ": hello"), aide);
        assertEquals(List.of("[Staff] [survival] " + REAL + ": hello"), lead);

        action.deliver("Nora", null, "from an older version, or Discord", "survival", null);
        assertEquals("[Staff] [survival] Nora: from an older version, or Discord", aide.getLast());
    }
}
