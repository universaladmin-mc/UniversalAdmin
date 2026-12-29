package dev.universaladmin.update;

import dev.universaladmin.action.Actor;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.util.ArrayList;
import java.util.List;

/**
 * The list of {@code /admin update} and its result as lines of text - with
 * buttons in the game, with the commands behind them for the console and
 * everybody else outside of it.
 */
public final class UpdateTexts {

    private final RestartOptions restart;

    public UpdateTexts(RestartOptions restart) {
        this.restart = restart;
    }

    /** @param buttons whether the reader can click */
    public List<String> list(MessageService messages, UpdateList list, boolean buttons) {
        List<String> lines = new ArrayList<>();
        lines.add(messages.get(MessageKey.of("update.list.header")));
        for (UpdateEntry entry : list.entries()) {
            StringBuilder line = new StringBuilder(entry(messages, entry));
            if (entry.newMajor()) {
                line.append(messages.get(MessageKey.of("update.list.major")));
            }
            if (entry.withCore()) {
                UpdateEntry core = list.core().orElseThrow();
                line.append(messages.get(MessageKey.of("update.list.with-core"), core.newest()));
                if (core.newMajor()) {
                    line.append(messages.get(MessageKey.of("update.list.major")));
                }
            }
            if (!entry.target().running()) {
                line.append(messages.get(MessageKey.of("update.list.switched-off")));
            }
            if (entry.withdrawn() != null) {
                line.append(entry.status() == UpdateEntry.Status.WAITING
                        ? messages.get(MessageKey.of("update.list.withdrawn"), entry.withdrawn().file())
                        : messages.get(MessageKey.of("update.list.replaces-withdrawn"), entry.withdrawn().version()));
            }
            List<String> stops = entry.target().isCore() ? stops(messages, list) : List.of();
            List<String> offers = offers(messages, list, entry, buttons ? "update.button." : "update.console.");
            if (buttons) {
                offers.forEach(line::append);
                lines.add(line.toString());
                lines.addAll(stops);
            } else {
                lines.add(line.toString());
                lines.addAll(stops);
                lines.addAll(offers);
            }
        }
        if (!list.installable().isEmpty()) {
            lines.add(messages.get(MessageKey.of(buttons ? "update.button.all" : "update.console.all")));
        }
        return lines;
    }

    private static String entry(MessageService messages, UpdateEntry entry) {
        return switch (entry.status()) {
            case CURRENT -> messages.get(MessageKey.of("update.list.current"), entry.name(), entry.installed());
            case AVAILABLE -> messages.get(MessageKey.of("update.list.available"), entry.name(), entry.installed(), entry.newest());
            case WAITING -> messages.get(MessageKey.of("update.list.waiting"), entry.name(), entry.installed(), entry.newest());
            case BLOCKED -> messages.get(MessageKey.of("update.list.blocked"), entry.name(), entry.installed(), entry.newest(),
                    MessageService.markup(entry.problem().text(messages)));
            case UNKNOWN -> messages.get(MessageKey.of("update.list.unknown"), entry.name(), entry.installed(),
                    MessageService.markup(entry.problem().text(messages)));
        };
    }

    /** A line for each extension that would not run any more with the new UniversalAdmin. */
    private static List<String> stops(MessageService messages, UpdateList list) {
        return list.stopped().stream().map(extension -> messages.get(
                MessageKey.of(list.offersNewerOf(extension) ? "update.list.stops-both" : "update.list.stops"),
                extension.name(), extension.installed(), extension.oldest())).toList();
    }

    /** What is new, and installing only this one. */
    private static List<String> offers(MessageService messages, UpdateList list, UpdateEntry entry, String keys) {
        List<String> offers = new ArrayList<>();
        if (entry.status() != UpdateEntry.Status.CURRENT) {
            entry.releaseNotes().ifPresent(page -> offers.add(messages.get(MessageKey.of(keys + "notes"), page)));
        }
        if (entry.status() == UpdateEntry.Status.AVAILABLE) {
            offers.add(entry.withCore()
                    ? messages.get(MessageKey.of(keys + "only-with-core"), entry.name(), list.core().orElseThrow().newest())
                    : messages.get(MessageKey.of(keys + "only"), entry.name()));
        }
        return offers;
    }

    /** What was installed and what was not, and how to go on. */
    public List<String> results(MessageService messages, List<UpdateApplyResult> results, Actor reader, boolean buttons) {
        List<String> lines = new ArrayList<>();
        for (UpdateApplyResult result : results) {
            lines.add(result.applied()
                    ? messages.get(MessageKey.of("update.result.applied"), result.name(), result.version())
                    : messages.get(MessageKey.of("update.result.failed"), result.name(), result.version(),
                            MessageService.markup(result.problem().text(messages))));
        }
        if (results.stream().anyMatch(UpdateApplyResult::applied)) {
            StringBuilder next = new StringBuilder(messages.get(MessageKey.of("update.result.restart")));
            String keys = buttons ? "update.button." : "update.console.";
            if (restart.mayRestart(reader)) {
                next.append(messages.get(MessageKey.of(keys + "restart")));
            }
            if (buttons && restart.mayPlan(reader)) {
                next.append(messages.get(MessageKey.of("update.button.plan-restart")));
            }
            lines.add(next.toString());
        }
        return lines;
    }
}
