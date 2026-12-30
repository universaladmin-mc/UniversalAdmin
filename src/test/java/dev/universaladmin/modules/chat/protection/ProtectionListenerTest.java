package dev.universaladmin.modules.chat.protection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.destroystokyo.paper.ClientOption;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.chat.ChatService;
import dev.universaladmin.modules.chat.protection.detect.BlockedWords;
import dev.universaladmin.modules.chat.protection.detect.WordEntry;
import dev.universaladmin.status.PlayerStatus;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.chat.SignedMessage;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.command.CommandMap;
import org.bukkit.entity.Player;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.inventory.meta.BookMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** The check as the server calls it; the rules themselves are {@link ChatProtectionTest}'s. */
class ProtectionListenerTest {

    private final ProtectionFixture fixture = new ProtectionFixture();
    private final ServiceRegistry services = new ServiceRegistry();
    private final ViolationService violations = mock(ViolationService.class);
    private final Player writer = player();
    private final ChatRenderer renderer = (source, name, message, viewer) -> Component.text("Writer: ").append(message);
    private MockedStatic<Bukkit> bukkit;
    private final ChatService chat = new ChatService(fixture.clock);
    private ProtectionListener listener;

    @BeforeEach
    void setUp() {
        bukkit = Mockito.mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(writer));
        CommandMap commands = mock(CommandMap.class);
        when(commands.getKnownCommands()).thenReturn(Map.of());
        bukkit.when(Bukkit::getCommandMap).thenReturn(commands);
        ChatProtection protection = new ChatProtection(fixture.settings,
                () -> BlockedWords.of(List.of(WordEntry.parse("badword"))), fixture.clock);
        listener = new ProtectionListener(protection, violations, RealMessages.load("en_US"), fixture.settings, services, chat);
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    private static Player player() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn("Writer");
        when(player.locale()).thenReturn(Locale.US);
        when(player.displayName()).thenReturn(Component.text("Writer"));
        when(player.getClientOption(ClientOption.CHAT_VISIBILITY)).thenReturn(ClientOption.ChatVisibility.FULL);
        return player;
    }

    private static List<String> receivedBy(Player player) {
        List<String> messages = new ArrayList<>();
        doAnswer(call -> messages.add(MessageComponents.plain(call.getArgument(0)))).when(player).sendMessage(any(Component.class));
        return messages;
    }

    private AsyncChatEvent chat(String text, Audience... viewers) {
        AsyncChatEvent event = new AsyncChatEvent(true, writer, new HashSet<>(Set.of(viewers)), renderer, Component.text(text),
                Component.text(text), SignedMessage.system(text, Component.text(text)));
        listener.onChat(event);
        if (!event.isCancelled()) {
            listener.onDelivery(event);
        }
        return event;
    }

    private PlayerCommandPreprocessEvent command(String line) {
        PlayerCommandPreprocessEvent event = new PlayerCommandPreprocessEvent(writer, line, Set.of());
        listener.onCommand(event);
        return event;
    }

    @Test
    void anUnchangedMessageIsLeftAsItCame() {
        Player reader = player();

        AsyncChatEvent event = chat("hello there", reader);

        assertEquals(Set.of(reader), event.viewers());
        assertEquals(event.originalMessage(), event.message());
        verify(reader, never()).sendMessage(any(Component.class));
        verify(violations, never()).report(any(), any(), any(), any());
    }

    /** The signed original would come along with the changed message: players get one of the server instead. */
    @Test
    void theOriginalOfAStarredMessageReachesNoPlayer() {
        Player reader = player();
        Player hidesChat = player();
        when(hidesChat.getClientOption(ClientOption.CHAT_VISIBILITY)).thenReturn(ClientOption.ChatVisibility.HIDDEN);
        List<String> received = receivedBy(reader);
        List<String> hidden = receivedBy(hidesChat);
        Audience console = mock(Audience.class);

        AsyncChatEvent event = chat("you badword", reader, hidesChat, console);

        assertFalse(event.isCancelled());
        assertEquals("you *******", MessageComponents.plain(event.message()));
        assertEquals(Set.of(console), event.viewers());
        assertEquals(List.of("Writer: you *******"), received);
        assertEquals(List.of(), hidden);
    }

    /** Slow mode counts messages, and this one never was one. */
    @Test
    void aBlockedMessageCostsNoSlowModeWait() {
        chat.setSlowMode(Duration.ofSeconds(10));
        chat.check(writer.getUniqueId(), false);

        assertTrue(chat("join example.com").isCancelled());

        assertInstanceOf(ChatService.Decision.Allowed.class, chat.check(writer.getUniqueId(), false));
        // A private message is not part of slow mode: blocking one must not end the wait for the chat.
        assertTrue(command("/msg Reader join example.com").isCancelled());
        assertInstanceOf(ChatService.Decision.SlowMode.class, chat.check(writer.getUniqueId(), false));
        assertTrue(command("/me likes example.com").isCancelled());
        assertInstanceOf(ChatService.Decision.Allowed.class, chat.check(writer.getUniqueId(), false));
    }

    @Test
    void lowerCaseNeedsNoSuchCare() {
        Player reader = player();

        AsyncChatEvent event = chat("WHERE IS EVERYBODY", reader);

        assertEquals("where is everybody", MessageComponents.plain(event.message()).toLowerCase(Locale.ROOT));
        assertEquals(Set.of(reader), event.viewers());
    }

    @Test
    void aBlockedMessageIsCancelledWithTheReason() {
        List<String> told = receivedBy(writer);

        AsyncChatEvent event = chat("join example.com");

        assertTrue(event.isCancelled());
        assertEquals(1, told.size());
        assertTrue(told.getFirst().contains("(example.com)") && told.getFirst().endsWith("[Edit]"), told.getFirst());
        verify(violations).report(any(), any(), anyString(), any());
    }

    @Test
    void aMutedPlayersMessageIsLeftToTheMute() {
        PlayerStatus status = mock(PlayerStatus.class);
        when(status.chatMute(writer.getUniqueId())).thenReturn(Optional.of(mock(PlayerStatus.Mute.class)));
        services.register(PlayerStatus.class, status);

        assertFalse(chat("join example.com").isCancelled());
        verify(violations, never()).report(any(), any(), any(), any());
    }

    /** What the mute stops anyway reaches nobody, so it is no violation - nor a reason for the next punishment. */
    @Test
    void whatAMuteStopsIsLeftToTheMute() {
        PlayerStatus status = mock(PlayerStatus.class);
        services.register(PlayerStatus.class, status);
        when(status.muteBlocksCommand(writer.getUniqueId(), "/msg Reader join example.com")).thenReturn(true);

        assertFalse(command("/msg Reader join example.com").isCancelled());
        verify(violations, never()).report(any(), any(), any(), any());
        // A command the owner took off the list of the mute does reach somebody.
        assertTrue(command("/me likes example.com").isCancelled());
        verify(violations).report(any(), any(), any(), any());

        when(status.muteBlocksWriting(writer.getUniqueId())).thenReturn(true);
        SignChangeEvent sign = sign("join", "example.com");
        listener.onSign(sign);
        verify(sign, never()).setCancelled(true);
        PlayerEditBookEvent book = book("join example.com");
        listener.onBook(book);
        verify(book, never()).setCancelled(true);
        verify(violations).report(any(), any(), any(), any());

        when(status.muteBlocksWriting(writer.getUniqueId())).thenReturn(false);
        listener.onSign(sign);
        verify(sign).setCancelled(true);
        listener.onBook(book);
        verify(book).setCancelled(true);
    }

    private SignChangeEvent sign(String... lines) {
        return sign(List.of("", "", "", ""), lines);
    }

    private SignChangeEvent sign(List<String> before, String... lines) {
        SignSide side = mock(SignSide.class);
        when(side.lines()).thenReturn(components(before));
        Sign sign = mock(Sign.class);
        when(sign.getSide(Side.BACK)).thenReturn(side);
        Block block = mock(Block.class);
        when(block.getState()).thenReturn(sign);
        SignChangeEvent event = mock(SignChangeEvent.class);
        when(event.getBlock()).thenReturn(block);
        when(event.getSide()).thenReturn(Side.BACK);
        when(event.getPlayer()).thenReturn(writer);
        when(event.lines()).thenReturn(components(List.of(lines)));
        return event;
    }

    private PlayerEditBookEvent book(String... pages) {
        return book(List.of(), pages);
    }

    private PlayerEditBookEvent book(List<String> before, String... pages) {
        BookMeta old = mock(BookMeta.class);
        when(old.pages()).thenReturn(components(before));
        BookMeta meta = mock(BookMeta.class);
        when(meta.pages()).thenReturn(components(List.of(pages)));
        PlayerEditBookEvent event = mock(PlayerEditBookEvent.class);
        when(event.getPlayer()).thenReturn(writer);
        when(event.getPreviousBookMeta()).thenReturn(old);
        when(event.getNewBookMeta()).thenReturn(meta);
        return event;
    }

    private static List<Component> components(List<String> texts) {
        return texts.stream().<Component>map(Component::text).toList();
    }

    /** Staff may write an invite on a sign; who adds a greeting below it did not. */
    @Test
    void whatWasOnASignBeforeIsNotThePlayers() {
        List<String> before = List.of("our discord", "discord.gg/meinserver", "", "");

        SignChangeEvent greeting = sign(before, "our discord", "discord.gg/meinserver", "hi", "");
        listener.onSign(greeting);
        SignChangeEvent moved = sign(before, "discord.gg/meinserver", "our discord", "", "");
        listener.onSign(moved);
        verify(greeting, never()).setCancelled(true);
        verify(moved, never()).setCancelled(true);
        verify(violations, never()).report(any(), any(), any(), any());

        for (List<String> lines : List.of(List.of("our discord", "discord.gg/meinserver", "join", "example.com"),
                List.of("our discord", "discord.gg/anotherone", "", ""),
                List.of("our discord", "discord.gg/meinserver", "discord.gg/meinserver", ""))) {
            SignChangeEvent own = sign(before, lines.toArray(String[]::new));
            listener.onSign(own);
            verify(own).setCancelled(true);
        }
    }

    /** One line was there and harmless, together with the new one it is an address. */
    @Test
    void whatAPlayerMakesOfAnOldTextIsTheirs() {
        SignChangeEvent added = sign(List.of("example", "", "", ""), "example", ".com", "", "");
        listener.onSign(added);
        verify(added).setCancelled(true);

        SignChangeEvent replaced = sign(List.of("staff", ".com", "", ""), "evil", ".com", "", "");
        listener.onSign(replaced);
        verify(replaced).setCancelled(true);
    }

    @Test
    void onlyTheOwnWordOnASignIsStarred() {
        SignChangeEvent event = sign(List.of("badword", "", "", ""), "badword", "you badword", "", "");

        listener.onSign(event);

        verify(event, never()).line(eq(0), any());
        verify(event).line(1, Component.text("you *******"));
        verify(violations).report(any(), any(), any(), any());
    }

    @Test
    void whatWasInABookBeforeIsNotThePlayers() {
        List<String> before = List.of("rules", "visit example.com");

        PlayerEditBookEvent more = book(before, "a new first page", "rules", "visit example.com for more");
        listener.onBook(more);
        verify(more, never()).setCancelled(true);
        verify(violations, never()).report(any(), any(), any(), any());

        PlayerEditBookEvent twice = book(before, "rules", "visit example.com", "visit example.com");
        listener.onBook(twice);
        verify(twice).setCancelled(true);
    }

    /** "Steve keeps writing join example.com" has to reach whoever can do something about it. */
    @Test
    void staffCanBeToldInPrivateWhatSomebodyWrote() {
        Player staff = player();
        when(staff.getName()).thenReturn("Mod");
        when(staff.isOnline()).thenReturn(true);
        when(staff.hasPermission(ProtectionPermissions.NOTIFY.value())).thenReturn(true);
        when(writer.canSee(staff)).thenReturn(true);
        bukkit.when(() -> Bukkit.getPlayerExact("mod")).thenReturn(staff);
        Player friend = player();
        when(writer.canSee(friend)).thenReturn(true);
        bukkit.when(() -> Bukkit.getPlayerExact("friend")).thenReturn(friend);

        assertFalse(command("/msg Mod Steve writes JOIN EXAMPLE.COM YOU BADWORD all the time").isCancelled());
        assertEquals("/msg Mod he said badword", command("/msg Mod he said badword").getMessage());
        verify(violations, never()).report(any(), any(), any(), any());
        assertTrue(command("/msg Friend join example.com").isCancelled());
        assertTrue(command("/msg Nobody join example.com").isCancelled());

        // Still no way to flood them.
        for (int i = 0; i < 3; i++) {
            command("/msg Mod number " + i + " writes example.com");
        }
        assertTrue(command("/msg Mod and another one").isCancelled());

        // That a message gets through must not tell who is there unseen.
        fixture.clock.pass(Duration.ofMinutes(1));
        when(writer.canSee(staff)).thenReturn(false);
        assertTrue(command("/msg Mod Steve writes join example.com").isCancelled());
    }

    /** Floodgate puts a sign before the names of Bedrock players. */
    @Test
    void namesOfBedrockPlayersAreNamesWithAndWithoutTheirSign() {
        Player killer = player();
        when(killer.getName()).thenReturn(".Badword");
        Player shadow = player();
        when(shadow.getName()).thenReturn("*XXSHADOWXX");
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(writer, killer, shadow));

        for (String text : List.of("hi .Badword", "hi Badword!", "*XXSHADOWXX hi", "XXSHADOWXX hi", "hi @.Badword")) {
            assertEquals(text, MessageComponents.plain(chat(text).message()));
        }
    }

    @Test
    void theSameToSeveralPlayersIsNoRepetition() {
        for (String friend : List.of("Alex", "Kim", "Max", "Tom")) {
            assertFalse(command("/msg " + friend + " happy new year").isCancelled(), friend);
            assertFalse(command("/tell " + friend.toUpperCase(Locale.ROOT) + " happy new year").isCancelled(), friend);
            fixture.clock.pass(Duration.ofSeconds(4));
        }
        assertFalse(command("/w alex happy new year").isCancelled());
        assertTrue(command("/w alex happy new year").isCancelled());
    }

    @Test
    void theBypassPermissionsWork() {
        when(writer.hasPermission(ProtectionRule.ADVERTISING.bypass().value())).thenReturn(true);
        assertFalse(chat("join example.com").isCancelled());
        assertEquals("example.com *******", MessageComponents.plain(chat("example.com badword").message()));

        when(writer.hasPermission(ProtectionPermissions.BYPASS.value())).thenReturn(true);
        assertEquals("example.com badword", MessageComponents.plain(chat("example.com badword").message()));
    }

    @Test
    void commandsKeepEverythingButTheText() {
        assertEquals("/minecraft:msg badword you *******", command("/minecraft:msg badword you badword").getMessage());
        assertTrue(command("/me visits example.com").isCancelled());
        assertFalse(command("/warp example.com").isCancelled());
    }
}
