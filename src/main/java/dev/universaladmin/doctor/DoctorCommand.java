package dev.universaladmin.doctor;

import dev.universaladmin.command.AdminCommand;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.command.RemoteConsole;
import dev.universaladmin.command.builtin.CorePermissions;
import dev.universaladmin.gui.GuiPage;
import dev.universaladmin.health.HealthStatus;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.permission.PermissionNode;
import java.util.List;
import java.util.stream.Collectors;

/**
 * {@code /admin doctor} - what is wrong with this server: the menu page for a
 * player, lines of text for the console and everybody outside the game.
 * {@code /admin doctor report} writes the file to attach to an issue.
 */
final class DoctorCommand implements AdminCommand {

    private static final String REPORT = "report";

    private final GuiPage page;

    DoctorCommand(GuiPage page) {
        this.page = page;
    }

    @Override
    public String name() {
        return "doctor";
    }

    @Override
    public PermissionNode permission() {
        return CorePermissions.DOCTOR;
    }

    @Override
    public MessageKey usage() {
        return MessageKey.of("command.doctor.usage");
    }

    @Override
    public MessageKey description() {
        return MessageKey.of("command.doctor.description");
    }

    @Override
    public List<String> complete(CommandInvocation invocation) {
        return invocation.argCount() <= 1 ? List.of(REPORT) : List.of();
    }

    @Override
    public void execute(CommandInvocation invocation) {
        if (invocation.arg(0).isEmpty()) {
            invocation.player().ifPresentOrElse(page::open, () -> {
                CommandInvocation reader = reader(invocation);
                reader.<Void, DoctorReport>run(DoctorActions.RUN, null, report -> print(reader, report));
            });
        } else if (invocation.argCount() == 1 && invocation.arg(0).get().equalsIgnoreCase(REPORT)) {
            reader(invocation).run(DoctorActions.REPORT, null);
        } else {
            invocation.usage(this);
        }
    }

    private static CommandInvocation reader(CommandInvocation invocation) {
        return RemoteConsole.reader(invocation, MessageKey.of("command.doctor.in-log"));
    }

    private static void print(CommandInvocation invocation, DoctorReport report) {
        DoctorTexts texts = DoctorTexts.forViewer(invocation.messages());
        if (report.findings().isEmpty()) {
            invocation.line("command.doctor.all-fine");
        } else {
            invocation.line("command.doctor.header", report.with(HealthStatus.FAIL).size(), report.with(HealthStatus.WARN).size());
        }
        for (DoctorLine line : report.findings()) {
            HealthStatus status = line.result().status();
            invocation.line(status == HealthStatus.FAIL ? "command.doctor.line-fail" : "command.doctor.line-warn",
                    texts.status(status), texts.name(line), texts.text(line));
        }
        if (!report.fine().isEmpty()) {
            invocation.line("command.doctor.line-ok", texts.status(HealthStatus.OK),
                    report.fine().stream().map(texts::name).distinct().collect(Collectors.joining(", ")));
        }
        invocation.line("command.doctor.more");
    }
}
