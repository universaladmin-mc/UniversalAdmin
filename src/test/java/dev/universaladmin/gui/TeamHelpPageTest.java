package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.permission.ExtensionRights;
import dev.universaladmin.permission.PermissionNode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.permissions.Permission;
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

    /** On a server that was updated the ranks lack what came later, and the page must not promise it. */
    @Test
    void aRankIsAskedWhatItBrings() {
        PermissionNode plan = PermissionNode.core("schedule.manage");
        assertTrue(TeamHelpPage.brings(new Permission("uarank.admin", Map.of(plan.value(), true)), plan));
        assertFalse(TeamHelpPage.brings(new Permission("uarank.admin", Map.of("universaladmin.server.restart", true)), plan));
        assertFalse(TeamHelpPage.brings(null, plan), "without the ranks nobody brings anything");
    }

    @Test
    void anExtensionIsOnlyMentionedWhereItIsAndWhereTheRankHasIt() {
        Predicate<PermissionNode> everything = node -> true;
        assertEquals(List.of(MessageKey.of("team.extensions.worldguard.admin")),
                ExtensionRights.of("admin", everything, node -> node.value().startsWith("universaladmin.worldguard.")));
        assertEquals(List.of(), ExtensionRights.of("admin", everything, node -> false));
        assertEquals(List.of(), ExtensionRights.of("admin", node -> false, everything));
    }

    /** One text for every line, in both languages; the names of the ranks are the ones of the permissions. */
    @Test
    void whatARankMayDoInAnExtensionHasAText() {
        Predicate<PermissionNode> everything = node -> true;
        for (String rank : List.of("helper", "moderator", "admin", "owner")) {
            List<MessageKey> texts = ExtensionRights.of(rank, everything, everything);
            assertTrue(texts.size() >= 3, rank);
            for (String language : new String[] {"en_US", "de_DE"}) {
                texts.forEach(text -> assertTrue(RealMessages.load(language).has(text), language + " " + text));
            }
        }
        assertTrue(ExtensionRights.isOne(PermissionNode.core("vault.give")));
        assertFalse(ExtensionRights.isOne(PermissionNode.core("players.view")));
    }
}
