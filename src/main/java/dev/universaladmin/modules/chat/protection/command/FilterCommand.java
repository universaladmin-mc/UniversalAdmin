package dev.universaladmin.modules.chat.protection.command;

import dev.universaladmin.command.BaseAdminCommand;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.chat.protection.BlockedWordsFile;
import dev.universaladmin.modules.chat.protection.ChatProtection;
import dev.universaladmin.modules.chat.protection.ProtectionPermissions;
import dev.universaladmin.modules.chat.protection.ProtectionRule;
import dev.universaladmin.modules.chat.protection.ProtectionSettings;
import dev.universaladmin.modules.chat.protection.ProtectionTexts;
import dev.universaladmin.modules.chat.protection.TextTrial;
import dev.universaladmin.modules.chat.protection.action.ProtectionActions;
import dev.universaladmin.settings.SettingsService;
import java.util.List;
import java.util.Locale;

/** {@code /admin filter <on|off|status|test <text>|add <word>|remove <word>|list>}. */
public final class FilterCommand extends BaseAdminCommand {

    private static final List<String> SUBCOMMANDS = List.of("on", "off", "status", "test", "add", "remove", "list");
    /** For whoever may look at the rules, but not change them. */
    private static final List<String> LOOKING = List.of("status", "test", "list");
    private static final int LISTED = 100;

    private final ChatProtection protection;
    private final TextTrial trial;
    private final BlockedWordsFile words;
    private final ProtectionTexts texts;
    private final SettingsService settings;

    public FilterCommand(ChatProtection protection, TextTrial trial, BlockedWordsFile words, ProtectionTexts texts, SettingsService settings) {
        super("filter", ProtectionPermissions.VIEW, MessageKey.of("commands.filter.usage"), MessageKey.of("commands.filter.description"));
        this.protection = protection;
        this.trial = trial;
        this.words = words;
        this.texts = texts;
        this.settings = settings;
    }

    @Override
    public void execute(CommandInvocation invocation) {
        String sub = invocation.arg(0).map(arg -> arg.toLowerCase(Locale.ROOT)).orElse("status");
        String rest = invocation.joinArgs(1).trim();
        switch (sub) {
            case "on", "off" -> invocation.run(ProtectionActions.CHANGE, ProtectionActions.Change.mainSwitch(sub.equals("on")));
            case "status" -> status(invocation);
            case "list" -> list(invocation);
            case "test", "add", "remove" -> {
                if (rest.isEmpty()) {
                    invocation.usage(this);
                } else if (sub.equals("test")) {
                    test(invocation, rest);
                } else {
                    invocation.run(sub.equals("add") ? ProtectionActions.ADD_WORD : ProtectionActions.REMOVE_WORD, rest);
                }
            }
            default -> invocation.usage(this);
        }
    }

    private void status(CommandInvocation invocation) {
        invocation.reply(protection.enabled() ? "commands.filter.status-on" : "commands.filter.status-off");
        for (ProtectionRule rule : ProtectionRule.values()) {
            boolean on = settings.get(ProtectionSettings.of(rule).enabled());
            invocation.line(on ? "commands.filter.rule-on" : "commands.filter.rule-off",
                    texts.name(rule), texts.limit(rule), texts.reaction(rule));
        }
    }

    private void list(CommandInvocation invocation) {
        List<String> entries = words.entries();
        if (entries.isEmpty()) {
            invocation.reply("commands.filter.list-empty", BlockedWordsFile.FILE_NAME);
            return;
        }
        invocation.reply("commands.filter.list", entries.size(), String.join(", ", entries.subList(0, Math.min(entries.size(), LISTED))));
        if (entries.size() > LISTED) {
            invocation.line("commands.filter.list-more", entries.size() - LISTED, BlockedWordsFile.FILE_NAME);
        }
    }

    private void test(CommandInvocation invocation, String text) {
        List<TextTrial.Line> lines = trial.of(text);
        invocation.reply(lines.getFirst().key(), lines.getFirst().args().toArray());
        lines.stream().skip(1).forEach(line -> invocation.line(line.key(), line.args().toArray()));
    }

    @Override
    public List<String> complete(CommandInvocation invocation) {
        boolean mayChange = invocation.hasPermission(ProtectionPermissions.MANAGE);
        if (invocation.argCount() <= 1) {
            return mayChange ? SUBCOMMANDS : LOOKING;
        }
        return mayChange && invocation.argCount() == 2 && invocation.args().getFirst().equalsIgnoreCase("remove") ? words.entries() : List.of();
    }
}
