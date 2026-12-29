package dev.universaladmin.modules.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionEvent;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.action.Source;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.moderation.action.ModerationActionIds;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.settings.SettingsService;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** Where players and staff see the number of a punishment, with the shipped texts. */
class PunishmentNumbersTest {

    private static final UUID STEVE = UUID.randomUUID();

    private final MessageService messages = RealMessages.load("en_US");
    private final SettingsService settings = mock(SettingsService.class);
    private final NetworkService network = mock(NetworkService.class);
    private final PunishmentEnforcer enforcer = new PunishmentEnforcer(messages, settings, network, new FreezeRuntimeState());

    private static Punishment punishment(PunishmentType type, long number) {
        return Punishment.issue(type, STEVE, "Steve", null, null, "SecretAdmin", "Griefing", null).withId(number);
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private static Player player(UUID id) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(id);
        when(player.locale()).thenReturn(Locale.US);
        return player;
    }

    @Test
    void theBanScreenShowsTheNumberAndNothingElseNew() {
        assertEquals("You are permanently banned.\nReason: Griefing\nBan #1234", plain(enforcer.banScreen(punishment(PunishmentType.BAN, 1234))));
        assertEquals("Du bist dauerhaft gebannt.\nGrund: Griefing\nBann #1234",
                plain(LocaleScope.call("de_DE", () -> enforcer.banScreen(punishment(PunishmentType.BAN, 1234)))));
    }

    @Test
    void theOwnersLineEndsTheBanScreen() {
        when(settings.get(ModerationSettings.BAN_SCREEN_EXTRA_LINE)).thenReturn("<red>Appeal: <white>https://example.com");

        Component screen = enforcer.banScreen(punishment(PunishmentType.IP_BAN, 5));

        assertEquals("You are permanently banned.\nReason: Griefing\nBan #5\nAppeal: https://example.com", plain(screen));
        Component line = screen.children().getLast().children().getLast();
        assertEquals(NamedTextColor.RED, line.color());

        // The old colour codes are what owners copy from their old plugin.
        when(settings.get(ModerationSettings.BAN_SCREEN_EXTRA_LINE)).thenReturn("\u00a7cAppeal");
        assertEquals("You are permanently banned.\nReason: Griefing\nBan #5\nAppeal", plain(enforcer.banScreen(punishment(PunishmentType.BAN, 5))));
    }

    @Test
    void anEmptyTextShowsNoNumber() {
        MessageService own = new MessageService() {
            @Override
            public String get(MessageKey key, Object... args) {
                return key.value().startsWith("moderation.enforcement.number.") ? "" : messages.get(key, args);
            }
        };
        PunishmentEnforcer withoutNumber = new PunishmentEnforcer(own, settings, network, new FreezeRuntimeState());

        assertEquals("You are permanently banned.\nReason: Griefing", plain(withoutNumber.banScreen(punishment(PunishmentType.BAN, 5))));
    }

    @Test
    void kicksMutesAndWarningsShowItToo() {
        Player steve = player(STEVE);
        ArgumentCaptor<Component> seen = ArgumentCaptor.forClass(Component.class);
        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(STEVE)).thenReturn(steve);
            when(settings.get(ModerationSettings.FREEZE_BLOCK_MOVEMENT)).thenReturn(true);
            enforcer.enforce(punishment(PunishmentType.KICK, 1));
            enforcer.enforce(punishment(PunishmentType.MUTE, 2));
            enforcer.enforce(punishment(PunishmentType.WARN, 3));
            enforcer.enforce(punishment(PunishmentType.FREEZE, 4));
        }

        Mockito.verify(network).disconnect(any(), seen.capture());
        Mockito.verify(steve, Mockito.times(3)).sendMessage(seen.capture());
        assertEquals(List.of("You have been kicked.\nReason: Griefing\nKick #1", "You are permanently muted.\nReason: Griefing\nMute #2",
                "You have been warned.\nReason: Griefing\nWarning #3", "You have been frozen by a staff member.\nReason: Griefing"),
                seen.getAllValues().stream().map(PunishmentNumbersTest::plain).toList());
        assertFalse(seen.getAllValues().toString().contains("SecretAdmin"));
    }

    /** Also when the owner wrote a text of their own for it, which knows nothing of numbers. */
    @Test
    void theStaffNoticeEndsWithTheNumberToClick() {
        Player helper = player(UUID.randomUUID());
        when(helper.hasPermission(ModerationPermissions.NOTIFY.value())).thenReturn(true);
        when(settings.get(ModerationSettings.NOTIFY_STAFF)).thenReturn(true);
        List<Component> seen = new ArrayList<>();
        Mockito.doAnswer(sent -> seen.add(sent.getArgument(0))).when(helper).sendMessage(any(Component.class));
        StaffPunishmentNotifier notifier = new StaffPunishmentNotifier(messages, settings, new ImmediateScheduler());
        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(helper));
            notifier.announce(ModerationActionIds.BAN, punishment(PunishmentType.BAN, 77), "Admin", null, null);
            notifier.announce(ModerationActionIds.UNBAN, punishment(PunishmentType.BAN, 77), "Admin", null, "lobby");
        }

        assertEquals("[Staff] Admin banned Steve (Permanent): Griefing #77", plain(seen.getFirst()));
        assertEquals("[lobby] [Staff] Admin unbanned Steve #77", plain(seen.getLast()));
        assertEquals(ClickEvent.runCommand("/admin punishment 77"), seen.getFirst().children().getLast().children().getFirst().clickEvent());
    }

    @Test
    void theAuditEntryKeepsTheNumbersOfAllThatWasIssuedOrLifted() {
        assertEquals(Map.of(AuditDetails.NUMBER, "7"),
                PunishmentNumbers.audited(ActionResult.success(punishment(PunishmentType.BAN, 7))).metadata());
        assertEquals(Map.of(AuditDetails.NUMBER, "7,9"), PunishmentNumbers.audited(ActionResult.success(
                List.of(punishment(PunishmentType.BAN, 7), punishment(PunishmentType.IP_BAN, 9)))).metadata());
        assertEquals(AuditDetails.EMPTY, PunishmentNumbers.audited(ActionResult.success("something else")));
        assertEquals(AuditDetails.EMPTY, PunishmentNumbers.audited(
                ActionResult.failure(ActionResult.FailureReason.NOT_FOUND, MessageKey.of("moderation.action.offline"))));
    }

    @Test
    void theNewestNumbersAreTheOnesToComplete() {
        RecentNumbers recent = new RecentNumbers();
        recent.addAll(List.of(3L, 2L, 1L));
        IntStream.rangeClosed(4, 12).forEach(number -> recent.onActionEvent(
                executed(ModerationActionIds.BAN, punishment(PunishmentType.BAN, number))));
        // Lifting an old one does not bring it back.
        recent.onActionEvent(executed(ModerationActionIds.UNBAN, List.of(punishment(PunishmentType.BAN, 1))));

        assertEquals(List.of("12", "11", "10", "9", "8", "7", "6", "5", "4", "3"), recent.newest());
    }

    private static <R> ActionEvent executed(ActionId id, R value) {
        return new ActionEvent.Executed<>(id, new ActionContext(Actor.console(), Source.COMMAND), null,
                (ActionResult.Success<R>) ActionResult.success(value));
    }
}
