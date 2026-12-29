package dev.universaladmin.modules.moderation.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.audit.AuditEvent;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.gui.PlayerTools;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.modules.moderation.ModerationPunishmentIndexMigration;
import dev.universaladmin.modules.moderation.ModerationPunishmentMigration;
import dev.universaladmin.modules.moderation.ModerationSettings;
import dev.universaladmin.modules.moderation.MuteKindMigration;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentService;
import dev.universaladmin.modules.moderation.PunishmentTemplateMigration;
import dev.universaladmin.modules.moderation.PunishmentType;
import dev.universaladmin.modules.moderation.RecentNumbers;
import dev.universaladmin.modules.moderation.action.Lifting;
import dev.universaladmin.modules.moderation.action.UnbanAction;
import dev.universaladmin.modules.moderation.importing.ImportTargets;
import dev.universaladmin.modules.moderation.importing.ImportedPunishment;
import dev.universaladmin.modules.moderation.jdbc.JdbcPunishmentNoteRepository;
import dev.universaladmin.modules.moderation.jdbc.JdbcPunishmentRepository;
import dev.universaladmin.modules.moderation.punishmentnotes.AddPunishmentNoteAction;
import dev.universaladmin.modules.moderation.punishmentnotes.PunishmentNote;
import dev.universaladmin.modules.moderation.punishmentnotes.PunishmentNotesMigration;
import dev.universaladmin.modules.moderation.templates.PunishmentTemplateService;
import dev.universaladmin.notice.NoticeReceipt;
import dev.universaladmin.notice.PlayerNotices;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import java.util.stream.Stream;
import javax.sql.DataSource;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

/** {@code /admin punishment} from the typed line to the database, with a real SQLite file. */
class PunishmentCommandTest {

    private static final UUID STEVE = UUID.randomUUID();
    private static final UUID MOD = UUID.randomUUID();

    @TempDir
    private Path dir;
    private DataSource dataSource;
    private PunishmentService punishments;
    private JdbcPunishmentNoteRepository notes;
    private ModerationCommands.Dependencies dependencies;
    private PunishmentCommand command;
    private ActionExecutor executor;
    private final AuditService audit = mock(AuditService.class);
    private final PlayerTools players = mock(PlayerTools.class);
    private final RecentNumbers recent = mock(RecentNumbers.class);
    private final Set<PermissionNode> permissions = new HashSet<>();
    private final Player mod = mock(Player.class);
    private final List<Component> answers = new ArrayList<>();
    private String language = "en_US";
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("punishments.db"), dir);
        MigrationRunner migrations = new MigrationRunner(dataSource, Logger.getAnonymousLogger());
        Stream.of(new ModerationPunishmentMigration(), new ModerationPunishmentIndexMigration(), new PunishmentTemplateMigration(),
                new MuteKindMigration(), new PunishmentNotesMigration()).forEach(migrations::register);
        migrations.runPending();
        ImmediateScheduler scheduler = new ImmediateScheduler();
        punishments = new PunishmentService(new JdbcPunishmentRepository(dataSource, scheduler));
        notes = new JdbcPunishmentNoteRepository(dataSource, scheduler);

        ActionRegistry actions = new ActionRegistry();
        when(audit.record(any())).thenReturn(CompletableFuture.completedFuture(null));
        executor = new ActionExecutor(actions, audit, Logger.getAnonymousLogger());
        actions.register(new AddPunishmentNoteAction(punishments, notes).definition("moderation"));
        actions.register(ActionDefinition.builder(new UnbanAction(new Lifting(punishments, executor))).permission(ModerationPermissions.UNBAN).build());

        SettingsService settings = mock(SettingsService.class);
        when(settings.get(ModerationSettings.EXPIRY_DATE_PATTERN)).thenReturn("yyyy-MM-dd");
        when(settings.get(ModerationSettings.EXPIRY_SHOW_TIMEZONE)).thenReturn(false);
        ServiceRegistry services = new ServiceRegistry();
        services.register(PlayerTools.class, players);
        dependencies = new ModerationCommands.Dependencies(punishments, null, null, settings, RealMessages.load("en_US"),
                new PunishmentTemplateService(punishments, Logger.getAnonymousLogger()), services);
        command = new PunishmentCommand(dependencies, Optional.of(notes), recent);

        permissions.addAll(List.of(ModerationPermissions.VIEW, ModerationPermissions.NOTES, ModerationPermissions.UNBAN));
        when(mod.locale()).thenReturn(Locale.US);
        answersOf(mod);
        bukkit = mockStatic(Bukkit.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        bukkit.close();
        ((AutoCloseable) dataSource).close();
    }

    private void answersOf(CommandSender sender) {
        doAnswer(message -> answers.add(message.getArgument(0))).when(sender).sendMessage(any(Component.class));
    }

    private CommandInvocation invocation(CommandSender sender, String... args) {
        Actor actor = sender == mod ? Actor.player(MOD, "Mod", permissions::contains) : Actor.console();
        return new CommandInvocation(sender, actor, "admin punishment", List.of(args), new CommandInvocation.CommandEnvironment(
                RealMessages.load(language), executor, new ImmediateScheduler(), Logger.getAnonymousLogger()));
    }

    /** What {@code sender} reads, without the chat prefix. */
    private List<String> run(CommandSender sender, String... args) {
        answers.clear();
        command.execute(invocation(sender, args));
        return answers.stream().map(PlainTextComponentSerializer.plainText()::serialize).map(line -> line.replaceFirst("^\\[UA] ", "")).toList();
    }

    private List<String> run(String... args) {
        return run(mod, args);
    }

    private Punishment ban(Instant until) {
        return punishments.issue(until == null ? PunishmentType.BAN : PunishmentType.TEMP_BAN, STEVE, "Steve", "10.1.2.3", null, "Admin",
                "X-ray", until).join();
    }

    private static List<ClickEvent> clicks(Component component) {
        List<ClickEvent> clicks = new ArrayList<>();
        if (component.clickEvent() != null) {
            clicks.add(component.clickEvent());
        }
        component.children().forEach(child -> clicks.addAll(clicks(child)));
        return clicks;
    }

    private static String day(Instant at) {
        return java.time.LocalDate.ofInstant(at, java.time.ZoneId.systemDefault()).toString();
    }

    @Test
    void showsEverythingAboutThePunishmentAndWhatCanBeDone() {
        punishments.recordKick(UUID.randomUUID(), "Alex", null, "Admin", "Spam").join();
        Punishment ban = ban(null);
        run("2", "note", "Clip:", "https://example.com/clip.");
        String today = day(ban.createdAt());

        assertEquals(List.of("Ban #2 - Steve [active]", "Reason: X-ray", "By: Admin, " + today, "Notes:",
                "- Mod, " + today + ": Clip: https://example.com/clip.", "[Profile] [Lift] [Add a note]"), run("#2"));
        assertEquals(List.of(ClickEvent.openUrl("https://example.com/clip")), clicks(answers.get(4)));
        // Only the number, so that a button still means the right player after a rename; what changes something waits for Enter.
        assertEquals(List.of(ClickEvent.runCommand("/admin punishment 2 profile"), ClickEvent.suggestCommand("/admin punishment 2 lift"),
                ClickEvent.suggestCommand("/admin punishment 2 note ")), clicks(answers.getLast()));
        assertFalse(answers.toString().contains("10.1.2.3"), "the address needs a permission of its own");
    }

    @Test
    void speaksGermanToo() {
        language = "de_DE";
        String today = day(ban(null).createdAt());
        run("1", "note", "Clip");

        assertEquals(List.of("Bann #1 - Steve [aktiv]", "Grund: X-ray", "Von: Admin, " + today, "Notizen:", "- Mod, " + today + ": Clip"),
                run(console(), "1"));
    }

    /** The player asks about "warning 1", and whether they ever saw it is the first question. */
    @Test
    void saysWhetherAWarningWasSeen() {
        Punishment warning = punishments.issue(PunishmentType.WARN, STEVE, "Steve", null, null, "Admin", "Spam", null).join();
        PlayerNotices waiting = mock(PlayerNotices.class);
        dependencies.services().register(PlayerNotices.class, waiting);
        when(waiting.receipts("warning", List.of(warning.id())))
                .thenReturn(CompletableFuture.completedFuture(Map.of(warning.id(), new NoticeReceipt(null, null))))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("database away")));

        assertEquals("Warning #1 - Steve [active] [not seen yet]", run("1").getFirst());
        assertEquals("Warning #1 - Steve [active]", run("1").getFirst(), "the rest is still worth reading");
    }

    private ConsoleCommandSender console() {
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);
        answersOf(console);
        return console;
    }

    @Test
    void withoutThePermissionForNotesNothingTellsOfThem() {
        ban(null);
        run("1", "note", "secret");
        permissions.remove(ModerationPermissions.NOTES);
        permissions.remove(ModerationPermissions.UNBAN);

        List<String> shown = run("1");

        assertFalse(shown.toString().contains("Notes") || shown.toString().contains("secret"), shown.toString());
        assertEquals("[Profile]", shown.getLast());
        run("1", "note", "me too");
        assertEquals(1, notes.newest(punishments.findById(1L).join().orElseThrow(), 10).join().size());
        assertEquals(List.of("profile"), command.complete(invocation(mod, "1", "")));
    }

    @Test
    void aNoteSaysWhoWroteItAndIsInTheAuditLog() {
        ban(null);

        assertEquals(List.of("Note on punishment #1 saved."), run("1", "note", "saw", "it", "live"));

        PunishmentNote note = notes.newest(punishments.findById(1L).join().orElseThrow(), 10).join().getFirst();
        assertEquals(new PunishmentNote(note.id(), 1, MOD, "Mod", "saw it live", note.createdAt()), note);
        ArgumentCaptor<AuditEvent> entry = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(entry.capture());
        assertEquals("Wrote a note on punishment #1: saw it live", entry.getValue().summary());
        assertEquals(STEVE.toString(), entry.getValue().target().id());
    }

    @Test
    void aNoteThatIsTooLongIsRefusedNotCut() {
        ban(null);

        assertEquals(List.of("That note is too long (at most 512 characters)."), run("1", "note", "x".repeat(513)));
        assertEquals(List.of(), notes.newest(punishments.findById(1L).join().orElseThrow(), 10).join());
        assertTrue(run("1", "note").getFirst().startsWith("Usage: /admin punishment <number>"));
    }

    /** Whoever may not act against a player has no say about their punishments either. */
    @Test
    void aGuardIsAskedAboutThePunishedPlayer() {
        ban(null);
        executor.addGuard((context, action, player) -> STEVE.equals(player.playerId())
                ? Optional.of(ValidationError.of(ActionResult.FailureReason.NOT_PERMITTED, MessageKey.of("command.error.self-target")))
                : Optional.empty());

        run("1", "note", "no");

        assertEquals(List.of(), notes.newest(punishments.findById(1L).join().orElseThrow(), 10).join());
    }

    @Test
    void liftsWhatIsInForceAndSaysWhenThereIsNothingLeft() {
        ban(null);

        assertTrue(run("1", "lift").getFirst().contains("Steve"));
        assertFalse(punishments.findById(1L).join().orElseThrow().active());

        List<String> shown = run("1");
        assertEquals("Ban #1 - Steve [lifted by Mod]", shown.getFirst());
        assertEquals("[Profile] [Add a note]", shown.getLast());
        assertEquals(List.of("Punishment #1 is not in force, so there is nothing to lift."), run("1", "lift"));
    }

    @Test
    void showsHowLongAndOnlyTheNewestNotes() {
        ban(Instant.now().plusSeconds(3600 * 24 * 3));
        for (int i = 1; i <= 11; i++) {
            run("1", "note", "note " + i + ".");
        }

        List<String> shown = run("1");

        assertTrue(shown.stream().anyMatch(line -> line.startsWith("Until: ") && line.contains("(3 days left)")), shown.toString());
        assertTrue(shown.stream().anyMatch(line -> line.endsWith("note 11.")) && shown.stream().noneMatch(line -> line.endsWith("note 1.")));
        assertTrue(shown.stream().anyMatch(line -> line.startsWith("- there are older ones")), shown.toString());
    }

    @Test
    void opensTheProfileOfThePlayerWhateverTheyAreCalledNow() {
        ban(null);

        run("1", "profile");
        verify(players).openProfile(mod, new PlayerRef(STEVE, "Steve"));

        assertEquals(List.of("Only players can use this command."), run(console(), "1", "profile"));
    }

    @Test
    void saysWhatIsWrongWithTheNumber() {
        assertEquals(List.of("There is no punishment #7."), run("7"));
        assertEquals(List.of("There is no punishment #7."), run("7", "note", "x"));
        for (String wrong : List.of("Steve", "-1", "#", "1.5", "99999999999999999999")) {
            assertEquals(List.of("Not a valid number: " + wrong), run(wrong));
        }
        assertTrue(run().getFirst().startsWith("Usage: /admin punishment <number>"));
        assertTrue(run("1", "delete").getFirst().startsWith("Usage: /admin punishment <number>"));
    }

    /** It is asked with every key pressed. */
    @Test
    void completionNeverAsksTheDatabase() throws Exception {
        when(recent.newest()).thenReturn(List.of("12", "11"));
        ((AutoCloseable) dataSource).close();

        assertEquals(List.of("12", "11"), command.complete(invocation(mod, "")));
        assertEquals(List.of("note", "lift", "profile"), command.complete(invocation(mod, "12", "")));
        assertEquals(List.of(), command.complete(invocation(mod, "12", "note", "")));
    }

    /** A player with an hour for spam and a permanent ban for cheating appeals against the first one. */
    @Test
    void liftsThisBanAndSaysWhichOneIsLeft() {
        ban(Instant.now().plusSeconds(3600));
        ban(null);

        assertEquals(List.of("Lifted ban #1. Steve stays banned because of #2."), run("1", "lift"));
        assertEquals(List.of(ClickEvent.runCommand("/admin punishment 2")), clicks(answers.getFirst()));
        assertTrue(punishments.findById(2L).join().orElseThrow().active());

        language = "de_DE";
        ban(null);
        assertEquals(List.of("Bann #2 aufgehoben. Steve bleibt gebannt wegen #3."), run(console(), "2", "lift"));
    }

    /** What the vanilla ban list, AdvancedBan and LiteBans have besides players: an address, which is stored as the name. */
    @Test
    void anImportedAddressIsOnlyForWhoMaySeeAddresses() {
        for (String address : List.of("203.0.113.77", "2001:db8:85a3:8d3:1319:8a2e:370:7348")) {
            new JdbcPunishmentRepository(dataSource, new ImmediateScheduler()).save(new ImportedPunishment("ip:" + address, PunishmentType.IP_BAN,
                    ImportTargets.forIp(address), ImportTargets.nameForIp(address), address, null, "CONSOLE", "VPN", null, null, true,
                    null, null, null).toPunishment("vanilla")).join();
        }

        List<String> shown = run("1");
        assertEquals("IP-ban #1 - IP address [active]", shown.getFirst());
        assertEquals("[Lift] [Add a note]", shown.getLast());
        assertEquals(List.of("Punishment #1 is an IP ban without a player, so there is no profile."), run("1", "profile"));
        run("1", "note", "from", "the", "old", "server");
        ArgumentCaptor<AuditEvent> entry = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(entry.capture());
        assertFalse(entry.getValue().toString().contains("203.0.113.77"), entry.getValue().toString());
        assertEquals(List.of("Unbanned IP address (1 ban(s) lifted)."), run("1", "lift"));
        language = "de_DE";
        assertEquals("IP-Bann #2 - 2001:db8:85a3:8d3:1319:8a2e:370:7348 [aktiv]", run(console(), "2").getFirst());

        language = "en_US";
        permissions.add(ModerationPermissions.ADDRESSES);
        assertEquals("IP-ban #1 - 203.0.113.77 [lifted by Mod]", run("1").getFirst());
        assertEquals("IP-ban #2 - 2001:db8:85a3:8d3:1319:8a2e:370:7348 [active]", run("2").getFirst());
    }

    /** What the team wrote about a colleague's punishment. */
    @Test
    void theNotesOnOnesOwnPunishmentStayWithTheOthers() {
        punishments.issue(PunishmentType.WARN, MOD, "Mod", null, null, "Owner", "Tone", null).join();
        run(console(), "1", "note", "second", "time");

        List<String> shown = run("1");
        assertFalse(shown.toString().contains("Notes") || shown.toString().contains("second time"), shown.toString());
        assertEquals("[Profile]", shown.getLast());
        assertEquals(List.of("You cannot do that to yourself."), run("1", "note", "I", "was", "right"));
        assertTrue(run(console(), "1").toString().contains("second time"));
    }

    /** German rules are cited with a section sign, which the game takes for a colour. */
    @Test
    void aSectionSignDoesNotDamageANote() {
        ban(null);
        run(console(), "1", "note", "Verstoß", "gegen", "§3", "Abs.", "2,", "siehe", "https://example.com/regeln#§3");

        List<String> shown = run("1");

        assertTrue(shown.stream().anyMatch(line -> line.endsWith("Verstoß gegen &3 Abs. 2, siehe https://example.com/regeln#&3")), shown.toString());
        assertEquals(List.of(), clicks(answers.get(4)));
    }

    /** A database whose punishments were emptied counts from 1 again, and the notes of the old #1 are still there. */
    @Test
    void notesFromBeforeThePunishmentBelongToAnotherOne() throws Exception {
        ban(null);
        run("1", "note", "about", "somebody", "else");
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("UPDATE ua_punishment_notes SET created_at = created_at - 86400000");
        }

        assertTrue(run("1").contains("Notes: none"));
        run("1", "note", "about", "Steve");
        List<String> shown = run("1");
        assertTrue(shown.stream().anyMatch(line -> line.endsWith("about Steve")), shown.toString());
        assertFalse(shown.toString().contains("somebody else"), shown.toString());
    }

    @Test
    void withoutATableForTheNotesEverythingElseWorks() {
        ban(null);
        command = new PunishmentCommand(dependencies, Optional.empty(), recent);

        List<String> shown = run("1");
        assertFalse(shown.toString().contains("Notes"), shown.toString());
        assertEquals("[Profile] [Lift]", shown.getLast());
        assertEquals(List.of("lift", "profile"), command.complete(invocation(mod, "1", "")));
        assertTrue(run("1", "note", "x").getFirst().startsWith("Notes on punishments are off"));
        assertEquals(List.of("Unbanned Steve (1 ban(s) lifted)."), run("1", "lift"));
    }
}
