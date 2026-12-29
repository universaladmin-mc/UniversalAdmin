package dev.universaladmin.modules.alerts.command;

import dev.universaladmin.command.BaseAdminCommand;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.command.CommandMessages;
import dev.universaladmin.command.builtin.CorePermissions;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.gui.GuiPage;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.alerts.action.ChooseAlertAction;
import dev.universaladmin.notification.AlertKind;
import dev.universaladmin.notification.StaffAlerts;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.bukkit.entity.Player;

/**
 * {@code /admin alerts} opens the switches, {@code /admin alerts list} writes
 * them into the chat, {@code /admin alerts <kind> [on|off]} is a switch.
 * Everybody who may open the menu has it, for the alerts they may get.
 */
public final class AlertsCommand extends BaseAdminCommand {

    private static final String LIST = "list";

    private final StaffAlerts alerts;
    private final GuiPage page;

    public AlertsCommand(StaffAlerts alerts, GuiPage page) {
        super("alerts", CorePermissions.MENU, MessageKey.of("commands.alerts.usage"), MessageKey.of("commands.alerts.description"));
        this.alerts = alerts;
        this.page = page;
    }

    @Override
    public void execute(CommandInvocation invocation) {
        Optional<Player> sender = invocation.player();
        if (sender.isEmpty()) {
            invocation.reply(CommandMessages.PLAYER_ONLY);
            return;
        }
        Player player = sender.get();
        if (invocation.argCount() == 0) {
            page.open(player);
        } else if (invocation.argCount() == 1 && invocation.args().getFirst().equalsIgnoreCase(LIST)) {
            list(invocation, player);
        } else if (invocation.argCount() <= 2) {
            choose(invocation, player);
        } else {
            invocation.usage(this);
        }
    }

    private void list(CommandInvocation invocation, Player player) {
        MessageService messages = invocation.messages();
        List<AlertKind> kinds = offered(invocation);
        invocation.line(kinds.isEmpty() ? "alerts.none" : "alerts.list.header");
        for (AlertKind kind : kinds) {
            invocation.line(alerts.wants(player, kind) ? "alerts.list.wanted" : "alerts.list.unwanted", shortName(kind), MessageService.markup(messages.get(kind.name())));
        }
    }

    private void choose(CommandInvocation invocation, Player player) {
        String name = invocation.args().getFirst();
        Optional<AlertKind> kind = offered(invocation).stream().filter(known -> shortName(known).equalsIgnoreCase(name)).findFirst();
        if (kind.isEmpty()) {
            invocation.reply("alerts.unknown", name);
            return;
        }
        String wanted = invocation.arg(1).map(word -> word.toLowerCase(Locale.ROOT)).orElse(alerts.wants(player, kind.get()) ? "off" : "on");
        if (!wanted.equals("on") && !wanted.equals("off")) {
            invocation.usage(this);
            return;
        }
        invocation.run(ChooseAlertAction.ID, new ChooseAlertAction.Input(kind.get().id().toString(), wanted.equals("on")));
    }

    /** The kinds the sender may get at all. */
    private List<AlertKind> offered(CommandInvocation invocation) {
        return alerts.kinds().stream().filter(kind -> invocation.hasPermission(kind.permission())).toList();
    }

    /** UniversalAdmin's own by their bare name, those of an extension with its namespace. */
    private static String shortName(AlertKind kind) {
        Key id = kind.id();
        return id.namespace().equals("core") ? id.name() : id.toString();
    }

    @Override
    public List<String> complete(CommandInvocation invocation) {
        if (invocation.argCount() > 1) {
            return invocation.argCount() == 2 && !invocation.args().getFirst().equalsIgnoreCase(LIST) ? List.of("on", "off") : List.of();
        }
        List<String> names = new ArrayList<>(offered(invocation).stream().map(AlertsCommand::shortName).toList());
        names.add(LIST);
        return names;
    }
}
