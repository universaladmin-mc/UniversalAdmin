package dev.universaladmin.modules.server.gui;

import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.server.ServerSettings;
import dev.universaladmin.modules.server.action.ServerActionIds;
import dev.universaladmin.modules.server.action.StopRequest;
import dev.universaladmin.modules.server.task.RestartScript;
import java.time.Duration;
import java.util.List;
import java.util.TreeSet;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Restart or stop: when, why, and what it means, in one form - which is the
 * question already (ADR 0037), nothing is asked after it.
 */
final class StopForm {

    /** At once, or in 1, 5 or 10 minutes. */
    private static final List<Integer> OFFERED = List.of(0, 60, 300, 600);
    private static final int REASON_LENGTH = 255;

    private final ServerGuiContext ctx;
    private final boolean shutdown;

    StopForm(ServerGuiContext ctx, boolean shutdown) {
        this.ctx = ctx;
        this.shutdown = shutdown;
    }

    void open(Player viewer, Runnable afterwards) {
        LocaleScope.run(ctx.messages().localeOf(viewer), () -> {
            int configured = ServerSettings.countdownSeconds(ctx.settings());
            Component title = text(shutdown ? "server.gui.home.shutdown" : "server.gui.home.restart");
            GuiForm.builder(title)
                    .message(text("server.gui.stop.countdown"))
                    .message(whatHappens())
                    .choice("in", text("server.gui.stop.when"), offered(configured).stream()
                            .map(seconds -> new GuiForm.Option(Integer.toString(seconds), time(seconds))).toList(), Integer.toString(configured))
                    .text("reason", text("server.gui.stop.reason"), "", REASON_LENGTH)
                    .toggle("tell", text("server.gui.stop.tell"), false)
                    .open(viewer, title, text("gui.cancel"), response -> {
                        String reason = response.text("reason").trim();
                        ServerGuiActions.runAction(ctx, viewer, shutdown ? ServerActionIds.SHUTDOWN_IN : ServerActionIds.RESTART_IN,
                                new StopRequest(Duration.ofSeconds(Integer.parseInt(response.choice("in"))), reason.isEmpty() ? null : reason,
                                        response.toggle("tell")),
                                afterwards);
                    }, afterwards);
        });
    }

    /** What becomes of the server. Without a restart script Paper only stops it - better read before than after the click. */
    Component whatHappens() {
        if (shutdown) {
            return text("server.gui.stop.shutdown-note");
        }
        RestartScript script = ctx.restartScript();
        return script.exists() ? text("server.gui.stop.restart-note")
                : text("server.task.restart.no-script", script.script(), script.configuredIn());
    }

    /** The usual times and the length of the configured countdown, which is the one chosen at first. */
    static List<Integer> offered(int configured) {
        TreeSet<Integer> seconds = new TreeSet<>(OFFERED);
        seconds.add(configured);
        return List.copyOf(seconds);
    }

    private Component time(int seconds) {
        if (seconds == 0) {
            return text("server.gui.stop.now");
        }
        if (seconds == 60) {
            return text("server.gui.stop.in-one-minute");
        }
        return seconds % 60 == 0 ? text("server.gui.stop.in-minutes", seconds / 60) : text("server.gui.stop.in-seconds", seconds);
    }

    private Component text(String key, Object... args) {
        return ComponentMessages.render(ctx.messages().get(MessageKey.of(key), args));
    }
}
