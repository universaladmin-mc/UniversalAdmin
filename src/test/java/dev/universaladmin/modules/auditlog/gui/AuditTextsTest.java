package dev.universaladmin.modules.auditlog.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.audit.AuditEvent;
import dev.universaladmin.audit.AuditEventType;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.permission.PermissionEvaluator;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

/** The audit log reads in the reader's language - and falls back to what was stored when it cannot. */
class AuditTextsTest {

    private static final Map<String, String> TEXTS = Map.of(
            "audit.entry.core.moderation-kick.title", "Kick",
            "audit.entry.core.moderation-kick.text", "{0} hat {2} gekickt: {3}",
            "audit.entry.core.players-heal.text", "{0} hat {1} geheilt",
            "audit.entry.core.players-gamemode.text", "{0} hat den Spielmodus von {1} auf {2} gesetzt",
            "audit.entry.core.worlds-weather-set.text", "{0} hat das Wetter in {2} auf {3} gestellt",
            "worlds.gui.weather.rain", "Regen");

    private static final MessageService MESSAGES = new MessageService() {
        @Override
        public String get(MessageKey key, Object... args) {
            String template = TEXTS.getOrDefault(key.value(), key.value());
            if (args.length == 0) {
                return template;
            }
            Object[] plain = new Object[args.length];
            for (int i = 0; i < args.length; i++) {
                plain[i] = args[i] instanceof MessageService.Markup markup ? markup.value() : args[i];
            }
            return MessageFormat.format(template, plain);
        }

        @Override
        public boolean has(MessageKey key) {
            return TEXTS.containsKey(key.value());
        }
    };

    private static AuditEvent event(String name, ActionTarget target, Map<String, Object> metadata, String summary) {
        AuditEvent.Builder builder = AuditEvent.builder(AuditEventType.core(name),
                Actor.player(UUID.randomUUID(), "Admin", PermissionEvaluator.allowAll()), Source.GUI, summary).metadata(metadata);
        if (target != null) {
            builder.target(target);
        }
        return builder.build();
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @Test
    void theSentenceUsesTheStoredValues() {
        AuditEvent kick = event("moderation.kick", null, Map.of("arg.0", "Notch", "arg.1", "Spam"), "Kicked Notch: Spam");

        assertEquals("Kick", plain(AuditTexts.title(MESSAGES, kick)));
        assertEquals("Admin hat Notch gekickt: Spam", plain(AuditTexts.sentence(MESSAGES, kick)));
    }

    @Test
    void theNumbersOfPunishmentsComeBehindTheSentence() {
        AuditEvent kick = event("moderation.kick", null, Map.of("arg.0", "Notch", "arg.1", "Spam", "number", "12"), "Kicked Notch: Spam");
        AuditEvent unban = event("moderation.unban", null, Map.of("number", "12,15"), "Unbanned Notch");

        assertEquals("Admin hat Notch gekickt: Spam #12", plain(AuditTexts.sentence(MESSAGES, kick)));
        assertEquals("Admin: Unbanned Notch #12, #15", plain(AuditTexts.sentence(MESSAGES, unban)));
        assertTrue(AuditTexts.isArg("number"), "not among the details once more");
    }

    /** Steve may have a second ban: then "unbanned" would be wrong. */
    @Test
    void onePunishmentLiftedByItsNumberIsNotAPardon() {
        for (var texts : Map.of(
                "en_US", List.of("Admin lifted ban #12 of Steve", "Admin lifted mute #12 of Steve", "Admin lifted freeze #12 of Steve",
                        "Admin unbanned Steve #12"),
                "de_DE", List.of("Admin hat Bann #12 von Steve aufgehoben", "Admin hat Mute #12 von Steve aufgehoben",
                        "Admin hat Freeze #12 von Steve aufgehoben", "Admin hat Steve entbannt #12")).entrySet()) {
            MessageService real = RealMessages.load(texts.getKey());
            List<String> read = new ArrayList<>();
            for (String name : List.of("moderation.unban", "moderation.unmute", "moderation.unfreeze")) {
                read.add(plain(AuditTexts.sentence(real,
                        event(name, null, Map.of("arg.0", "Steve", "arg.1", "12", "number", "12"), "Lifted #12 of Steve"))));
            }
            read.add(plain(AuditTexts.sentence(real,
                    event("moderation.unban", null, Map.of("arg.0", "Steve", "number", "12"), "Unbanned Steve"))));
            assertEquals(texts.getValue(), read);
        }
    }

    @Test
    void anOldEntryWithoutItsValuesKeepsItsStoredSummary() {
        AuditEvent kick = event("moderation.kick", null, Map.of(), "Kicked Notch: Spam");

        assertEquals("Admin: Kicked Notch: Spam", plain(AuditTexts.sentence(MESSAGES, kick)));
    }

    @Test
    void theTargetIsTheSecondPlaceholderAndNeedsNoValueOfItsOwn() {
        AuditEvent heal = event("players.heal", ActionTarget.player(UUID.randomUUID(), "Notch"), Map.of(), "core:players.heal: ...");

        assertEquals("Admin hat Notch geheilt", plain(AuditTexts.sentence(MESSAGES, heal)));
    }

    @Test
    void textValuesComeFromTheLanguageFilesAndLangValuesStayTranslatable() {
        AuditEvent weather = event("worlds.weather.set", null, Map.of("arg.0", "world", "arg.1", "text:worlds.gui.weather.rain"), "x");
        assertEquals("Admin hat das Wetter in world auf Regen gestellt", plain(AuditTexts.sentence(MESSAGES, weather)));

        AuditEvent gamemode = event("players.gamemode", ActionTarget.player(UUID.randomUUID(), "Notch"),
                Map.of("arg.0", "lang:gameMode.creative"), "x");
        Component sentence = AuditTexts.sentence(MESSAGES, gamemode);
        boolean translatable = sentence.children().stream().anyMatch(child -> child instanceof TranslatableComponent t
                && t.key().equals("gameMode.creative"));
        assertEquals(true, translatable || sentence instanceof TranslatableComponent, plain(sentence));
    }

    /** "Sarah switched vanish" says nothing; which way it went is stored since 2.5. */
    @Test
    void aSwitchSaysWhichWayItWent() {
        MessageService german = RealMessages.load("de_DE");
        AuditEvent on = event("moderation.vanish", null, Map.of("state", "on"), "Toggled vanish");
        AuditEvent off = event("moderation.vanish", null, Map.of("state", "off"), "Toggled vanish");
        AuditEvent old = event("moderation.vanish", null, Map.of(), "Toggled vanish");

        assertEquals("Vanish: an", plain(AuditTexts.title(german, on)));
        assertEquals("Admin hat Vanish eingeschaltet", plain(AuditTexts.sentence(german, on)));
        assertEquals("Vanish: aus", plain(AuditTexts.title(german, off)));
        assertEquals("Admin hat Vanish ausgeschaltet", plain(AuditTexts.sentence(german, off)));
        assertEquals("Vanish", plain(AuditTexts.title(german, old)));
        assertEquals("Admin hat Vanish umgeschaltet", plain(AuditTexts.sentence(german, old)));
    }

    @Test
    void aChangedSettingIsReadAsInTheMenu() {
        MessageService german = RealMessages.load("de_DE");
        ActionTarget target = ActionTarget.of("setting", "moderation.vanish.block-item-pickup", "moderation.vanish.block-item-pickup");
        AuditEvent change = AuditEvent.builder(AuditEventType.core("settings.set"), Actor.console(), Source.COMMAND, "Changed setting")
                .target(target).oldValue("true").newValue("false")
                .metadata(Map.of("arg.0", "moderation.vanish.block-item-pickup")).build();

        assertEquals("CONSOLE hat die Einstellung \"Keine Items aufheben im Vanish\" geändert", plain(AuditTexts.sentence(german, change)));
        assertEquals(Optional.of("an → aus"), AuditValues.change(german, change));
    }

    @Test
    void storedWordsAreTranslatedAndTheRestStays() {
        MessageService german = RealMessages.load("de_DE");
        AuditEvent entry = event("whitelist.add", null, Map.of(), "x");

        assertEquals("dauerhaft", AuditValues.value(german, entry, "permanent"));
        assertEquals("an", AuditValues.value(german, entry, "enabled"));
        assertTrue(AuditValues.value(german, entry, "expires 2027-01-05T10:00:00Z").startsWith("bis 05.01.2027"),
                AuditValues.value(german, entry, "expires 2027-01-05T10:00:00Z"));
        assertEquals("expires soon", AuditValues.value(german, entry, "expires soon"));
        assertEquals("0, 64, 0", AuditValues.value(german, entry, "0, 64, 0"));
        assertEquals(Optional.empty(), AuditValues.change(german, entry));
    }

    /** What the modules store is made for a file; the page says it in the viewer's language. */
    @Test
    void whatTheModulesStoreIsReadableToo() {
        MessageService german = RealMessages.load("de_DE");

        assertEquals("Friedlich", AuditValues.value(german, event("worlds.difficulty.set", null, Map.of(), "x"), "PEACEFUL"));
        assertEquals("Gewitter", AuditValues.value(german, event("worlds.weather.set", null, Map.of(), "x"), "THUNDER"));
        assertEquals("2 von 46 Plätzen belegt",
                AuditValues.value(german, event("players.inventory.clear", null, Map.of(), "x"), "2/46 slots occupied"));
        assertEquals("12 entfernt", AuditValues.value(german, event("performance.entities.clear", null, Map.of(), "x"), "removed=12"));
        assertEquals("wartet auf den Spieler", AuditValues.value(german, event("backups.restore", null, Map.of(), "x"), "waiting"));
        // A game rule of the same name is a game rule.
        assertEquals("PEACEFUL", AuditValues.value(german, event("worlds.gamerule.set", null, Map.of(), "x"), "PEACEFUL"));
    }

    /** The extension the text came from was removed, the entries about it stay. */
    @Test
    void aTextThatIsGoneIsStillReadable() {
        AuditEvent weather = event("worlds.weather.set", null, Map.of("arg.0", "world", "arg.1", "text:backup.tasks.backup-world.name"), "x");

        assertEquals("Admin hat das Wetter in world auf backup world gestellt", plain(AuditTexts.sentence(MESSAGES, weather)));
    }

    @Test
    void anActionWithoutTextsShowsItsTypeAndSummary() {
        AuditEvent other = event("something.else", null, Map.of(), "Did something");

        assertEquals("core:something.else", plain(AuditTexts.title(MESSAGES, other)));
        assertEquals("Admin: Did something", plain(AuditTexts.sentence(MESSAGES, other)));
    }
}
