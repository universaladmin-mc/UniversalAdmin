package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

class TeamHelpPageTest {

    @Test
    void thePluginThatGivesTheRightsIsNamed() {
        assertEquals(Optional.of("LuckPerms"), PermissionPlugin.find(List.of("Vault", "LuckPerms", "UniversalAdmin")::contains));
        assertEquals(Optional.of("GroupManager"), PermissionPlugin.find(List.of("Essentials", "GroupManager")::contains));
        assertEquals(Optional.empty(), PermissionPlugin.find(List.of("Vault", "Essentials")::contains));
    }

    /** The command must survive the language files: quotes and braces have a meaning there. */
    @Test
    void theCommandInTheChatIsReadyToUse() {
        for (String language : new String[] {"en_US", "de_DE"}) {
            MessageService messages = RealMessages.load(language);
            for (TeamHelpPage.Role role : TeamHelpPage.Role.values()) {
                assertTrue(messages.has(MessageKey.of("team.help.role." + role.key() + ".name")), role.key());
                assertTrue(messages.has(MessageKey.of("team.help.role." + role.key() + ".may")), role.key());
                var line = ComponentMessages.render(messages.get(MessageKey.of("team.help.role.luckperms"), "Helfer", role.node()));
                assertTrue(PlainTextComponentSerializer.plainText().serialize(line).contains("/lp user NAME permission set uarank." + role.key()));
                assertTrue(line.toString().contains("SUGGEST_COMMAND") || line.toString().contains("suggest_command"), line.toString());
            }
        }
    }
}
