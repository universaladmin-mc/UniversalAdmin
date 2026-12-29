package dev.universaladmin.modules.ranks.command;

import dev.universaladmin.command.BaseAdminCommand;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.ranks.RankTexts;
import dev.universaladmin.modules.ranks.RanksPermissions;
import dev.universaladmin.modules.ranks.RanksSettings;
import dev.universaladmin.modules.ranks.RightsVersion;
import dev.universaladmin.modules.ranks.StaffDirectory;
import dev.universaladmin.modules.ranks.StaffRank;
import dev.universaladmin.modules.ranks.StaffRecord;
import dev.universaladmin.modules.ranks.action.RankActions;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.settings.SettingsService;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/** {@code /admin ranks} lists the staff, {@code /admin ranks forget <player>} strikes somebody off. */
public final class RanksCommand extends BaseAdminCommand {

    private static final String FORGET = "forget";

    private final StaffDirectory staff;
    private final NetworkService network;
    private final SettingsService settings;
    private final Predicate<PermissionNode> exists;

    /** @param exists whether a permission is there on this server, for those of the extensions */
    public RanksCommand(StaffDirectory staff, NetworkService network, SettingsService settings, Predicate<PermissionNode> exists) {
        super("ranks", RanksPermissions.VIEW, MessageKey.of("commands.ranks.usage"), MessageKey.of("commands.ranks.description"));
        this.staff = staff;
        this.network = network;
        this.settings = settings;
        this.exists = exists;
    }

    @Override
    public void execute(CommandInvocation invocation) {
        if (invocation.argCount() == 0) {
            list(invocation);
        } else if (invocation.argCount() == 2 && invocation.args().get(0).equalsIgnoreCase(FORGET)) {
            String name = invocation.args().get(1);
            find(name).ifPresentOrElse(member -> invocation.run(RankActions.FORGET, new PlayerRef(member.playerId(), member.name())),
                    () -> invocation.reply("ranks.forget.unknown", name));
        } else {
            invocation.usage(this);
        }
    }

    private void list(CommandInvocation invocation) {
        List<StaffDirectory.Member> members = staff.members();
        MessageService messages = invocation.messages();
        invocation.line(members.isEmpty() ? "ranks.list.empty" : "ranks.list.header", members.size());
        for (StaffDirectory.Member member : members) {
            for (StaffRecord entry : member.records()) {
                invocation.line(network.enabled() ? "ranks.list.entry-server" : "ranks.list.entry", member.name(),
                        MessageService.markup(RankTexts.standing(messages, entry.standing())), RankTexts.day(entry.knownSince()),
                        RankTexts.source(messages, entry.standing()), RankTexts.day(entry.confirmedAt()), RankTexts.server(entry));
            }
        }
        RankTexts.operators(messages, settings.get(RanksSettings.PROTECT_OPERATORS))
                .forEach(line -> invocation.send(ComponentMessages.render(line)));
        RightsVersion version = RanksSettings.rightsVersion(settings);
        RankTexts.inExtensions(messages, version, exists).forEach(line -> invocation.send(ComponentMessages.render(line)));
        RankTexts.olderRights(messages, version, exists).forEach(line -> invocation.send(ComponentMessages.render(line)));
        RankTexts.advice(messages, staff).forEach(line -> invocation.send(ComponentMessages.render(line)));
        invocation.line("ranks.list.how-owner", StaffRank.OWNER.node().value());
        invocation.line("ranks.list.how-why");
        invocation.line("ranks.list.how", StaffRank.MODERATOR.node().value());
    }

    private Optional<StaffDirectory.Member> find(String name) {
        return staff.members().stream().filter(member -> member.name().equalsIgnoreCase(name)).findFirst();
    }

    private boolean outdated(StaffDirectory.Member member) {
        return staff.outdated(member.playerId()) != StaffDirectory.Outdated.NOTHING;
    }

    @Override
    public List<String> complete(CommandInvocation invocation) {
        if (!invocation.hasPermission(RanksPermissions.FORGET)) {
            return List.of();
        }
        return invocation.argCount() <= 1 ? List.of(FORGET)
                : invocation.argCount() == 2 && invocation.args().get(0).equalsIgnoreCase(FORGET)
                        ? staff.members().stream().filter(this::outdated).map(StaffDirectory.Member::name).toList()
                        : List.of();
    }
}
