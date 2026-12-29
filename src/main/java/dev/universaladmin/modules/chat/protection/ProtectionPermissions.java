package dev.universaladmin.modules.chat.protection;

import dev.universaladmin.permission.PermissionDefault;
import dev.universaladmin.permission.PermissionDefinition;
import dev.universaladmin.permission.PermissionNode;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.bukkit.permissions.Permissible;

/** Permission nodes of the chat protection. */
public final class ProtectionPermissions {

    /** See what the rules found. */
    public static final PermissionNode VIOLATIONS = PermissionNode.core("chat.protection.violations");
    /** Look at the rules and the word list, and test what they do to a text. */
    public static final PermissionNode VIEW = PermissionNode.core("chat.protection.view");
    /** Change rules and the word list; comes with the two above. */
    public static final PermissionNode MANAGE = PermissionNode.core("chat.protection.manage");
    /** Be told when a rule that tells staff found something. */
    public static final PermissionNode NOTIFY = PermissionNode.core("chat.protection.notify");
    /** Write without being checked at all; {@link ProtectionRule#bypass()} is the same for one rule. */
    public static final PermissionNode BYPASS = PermissionNode.core("chat.protection.bypass");

    private ProtectionPermissions() {
    }

    public static List<PermissionDefinition> all() {
        List<PermissionDefinition> all = new ArrayList<>(List.of(
                new PermissionDefinition(VIOLATIONS, "See violations of the chat rules", PermissionDefault.OP),
                new PermissionDefinition(VIEW, "Look at the chat rules and test them", PermissionDefault.OP),
                new PermissionDefinition(MANAGE, "Change the chat protection and see its violations", PermissionDefault.OP, Set.of(VIOLATIONS, VIEW)),
                new PermissionDefinition(NOTIFY, "Be told about violations of the chat rules", PermissionDefault.OP),
                new PermissionDefinition(BYPASS, "Write without being checked by the chat protection", PermissionDefault.OP)));
        for (ProtectionRule rule : ProtectionRule.values()) {
            all.add(new PermissionDefinition(rule.bypass(), "Write without being checked by the rule " + rule.id(), PermissionDefault.OP));
        }
        return List.copyOf(all);
    }

    /** Who watches over the chat. */
    static boolean watches(Permissible player) {
        return player.hasPermission(NOTIFY.value()) || player.hasPermission(MANAGE.value());
    }

    /** The rules {@code player} does not have to follow. */
    static Set<ProtectionRule> exemptions(Permissible player) {
        if (player.hasPermission(BYPASS.value())) {
            return EnumSet.allOf(ProtectionRule.class);
        }
        Set<ProtectionRule> exempt = EnumSet.noneOf(ProtectionRule.class);
        for (ProtectionRule rule : ProtectionRule.values()) {
            if (player.hasPermission(rule.bypass().value())) {
                exempt.add(rule);
            }
        }
        return exempt;
    }
}
