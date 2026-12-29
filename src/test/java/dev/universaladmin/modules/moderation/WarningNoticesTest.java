package dev.universaladmin.modules.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionEvent;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.moderation.action.ModerationActionIds;
import dev.universaladmin.modules.moderation.jdbc.JdbcPunishmentRepository;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.notice.NoticeReceipt;
import dev.universaladmin.notice.PlayerNotices;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

/** What becomes of a warning whose player is not there. */
class WarningNoticesTest {

    @TempDir
    Path dir;

    private final UUID mia = UUID.randomUUID();
    private final ServiceRegistry services = new ServiceRegistry();
    private final PlayerNotices waiting = mock(PlayerNotices.class);
    private final MessageService messages = RealMessages.load("en_US");
    private final SettingsService settings = mock(SettingsService.class);
    private DataSource dataSource;
    private PunishmentService punishments;
    private WarningNotices warnings;

    @BeforeEach
    void setUp() {
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("warnings.db"), dir);
        MigrationRunner runner = new MigrationRunner(dataSource, Logger.getAnonymousLogger());
        runner.register(new ModerationPunishmentMigration());
        runner.register(new PunishmentTemplateMigration());
        runner.register(new MuteKindMigration());
        runner.runPending();
        punishments = new PunishmentService(new JdbcPunishmentRepository(dataSource, new ImmediateScheduler()));
        services.register(PlayerNotices.class, waiting);
        warnings = new WarningNotices(services, punishments, messages);
        when(settings.get(ModerationSettings.EXPIRY_DATE_PATTERN)).thenReturn("yyyy-MM-dd HH:mm");
        when(settings.get(ModerationSettings.EXPIRY_SHOW_TIMEZONE)).thenReturn(false);
    }

    @AfterEach
    void tearDown() throws Exception {
        ((AutoCloseable) dataSource).close();
    }

    private Punishment warn(String reason) {
        return punishments.issue(PunishmentType.WARN, mia, "Mia", null, null, "SecretMod", reason, null).join();
    }

    private void executed(ActionId id, Punishment punishment) {
        warnings.onActionEvent(new ActionEvent.Executed<>(id, new ActionContext(Actor.console(), Source.COMMAND), null,
                new ActionResult.Success<>(punishment, Map.of())));
    }

    @Test
    void everyWarningWaitsForItsPlayer() {
        Punishment warning = warn("spam");
        executed(ModerationActionIds.WARN, warning);
        executed(ModerationActionIds.REMOVE_WARN, warning);
        executed(ModerationActionIds.MUTE, warning);

        verify(waiting).happened(WarningNotices.KIND, warning.id(), mia, warning.createdAt());
    }

    @Test
    void onlyWhoIsShownTheWarningCountsAsTold() {
        PunishmentEnforcer enforcer = new PunishmentEnforcer(messages, settings, mock(NetworkService.class), new FreezeRuntimeState(), warnings::told);
        Punishment warning = warn("spam");
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            enforcer.enforce(warning);
            verify(waiting, never()).told(any(), anyLong(), any(), any());

            Player player = mock(Player.class);
            when(player.locale()).thenReturn(java.util.Locale.US);
            bukkit.when(() -> Bukkit.getPlayer(mia)).thenReturn(player);
            enforcer.enforce(warning);
            verify(waiting).told(WarningNotices.KIND, warning.id(), mia, warning.createdAt());
        }
    }

    @Test
    void theTextNamesTheReasonAndNobodyFromTheStaff() {
        Punishment warning = warn("spam <red>");
        Punishment without = warn(null);
        Map<Long, UnaryOperator<String>> texts = warnings.texts(mia, List.of(warning.id(), without.id())).join();

        assertEquals("<yellow>You were warned 2 days ago:</yellow> <white>spam \\<red> <gray>(warning #" + warning.id() + ")", texts.get(warning.id()).apply("2 days ago"));
        assertEquals("<yellow>You were warned 2 days ago. <gray>(warning #" + without.id() + ")", texts.get(without.id()).apply("2 days ago"));
    }

    @Test
    void aWarningTakenBackHasNothingToSay() {
        Punishment first = warn("spam");
        Punishment second = warn("spam");
        punishments.removeWarn(first.id(), "Admin").join();

        assertEquals(java.util.Set.of(second.id()), warnings.texts(mia, List.of(first.id(), second.id(), 999L)).join().keySet());
    }

    @Test
    void staffSeeWhetherItWasRead() {
        Punishment warning = warn("spam");
        Instant seen = Instant.now();

        assertEquals("", describe(null, warning), "from before the update");
        assertEquals("<yellow>[not seen yet]", describe(new NoticeReceipt(null, null), warning));
        assertTrue(describe(new NoticeReceipt(seen, null), warning).startsWith("<gray>[seen 20"));
        assertTrue(describe(new NoticeReceipt(seen, seen), warning).startsWith("<green>[confirmed 20"));

        Punishment lifted = punishments.removeWarn(warning.id(), "Admin").join().orElseThrow();
        assertEquals("", describe(new NoticeReceipt(null, null), lifted), "nobody has to read it any more");
        assertFalse(describe(new NoticeReceipt(seen, null), lifted).isEmpty());
    }

    private String describe(NoticeReceipt receipt, Punishment warning) {
        return WarningNotices.describe(receipt, warning, "commands.history.seen", messages, settings);
    }

    @Test
    void onlyWarningsAreAskedFor() {
        assertEquals(Map.of(), WarningNotices.receipts(services,
                List.of(punishments.issue(PunishmentType.KICK, mia, "Mia", null, null, "Mod", "x", null).join())).join());
        verify(waiting, never()).receipts(any(), any());
    }
}
