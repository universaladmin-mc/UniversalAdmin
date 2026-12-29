package dev.universaladmin.modules.moderation;

import dev.universaladmin.action.ActionEvent;
import dev.universaladmin.action.ActionEventListener;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.moderation.action.ModerationActionIds;
import dev.universaladmin.notice.NoticeReceipt;
import dev.universaladmin.notice.NoticeSource;
import dev.universaladmin.notice.PlayerNotices;
import dev.universaladmin.settings.SettingsService;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * Warnings for {@link PlayerNotices}: every one issued - by a command, a
 * template, Discord, the chat protection, they are all the same action -
 * waits until its player has seen it. Like the message to a player who is
 * online, the text names the reason and not who issued it.
 */
public final class WarningNotices implements ActionEventListener, NoticeSource {

    static final String KIND = "warning";
    /** More warnings in force than anybody has. */
    private static final int WARNINGS_LOOKED_AT = 500;

    private final ServiceRegistry services;
    private final PunishmentService punishments;
    private final MessageService messages;

    WarningNotices(ServiceRegistry services, PunishmentService punishments, MessageService messages) {
        this.services = services;
        this.punishments = punishments;
        this.messages = messages;
    }

    /** Before the player is told: whether they are here at all is not known yet. */
    @Override
    public void onActionEvent(ActionEvent event) {
        if (event instanceof ActionEvent.Executed<?, ?> executed && executed.id().equals(ModerationActionIds.WARN)
                && executed.result().value() instanceof Punishment warning) {
            services.get(PlayerNotices.class).ifPresent(notices ->
                    notices.happened(KIND, warning.id(), warning.targetId(), warning.createdAt()));
        }
    }

    /** The warned player is on this server and was just told. */
    void told(Punishment warning) {
        services.get(PlayerNotices.class).ifPresent(notices ->
                notices.told(KIND, warning.id(), warning.targetId(), warning.createdAt()));
    }

    @Override
    public String kind() {
        return KIND;
    }

    /** Only warnings that are still in force. */
    @Override
    public CompletableFuture<Map<Long, UnaryOperator<String>>> texts(UUID playerId, Collection<Long> refs) {
        Set<Long> wanted = Set.copyOf(refs);
        Instant now = Instant.now();
        return punishments.history(new PunishmentQuery(playerId, Set.of(PunishmentType.WARN), true, WARNINGS_LOOKED_AT))
                .thenApply(warnings -> warnings.stream()
                        .filter(warning -> wanted.contains(warning.id()) && warning.isActiveAt(now))
                        .collect(Collectors.toMap(Punishment::id, this::text)));
    }

    private UnaryOperator<String> text(Punishment warning) {
        return ago -> (warning.reason() == null || warning.reason().isBlank()
                ? messages.get(MessageKey.of("moderation.notice.warned-no-reason"), ago)
                : messages.get(MessageKey.of("moderation.notice.warned"), ago, warning.reason()))
                + messages.get(MessageKey.of("moderation.enforcement.number.warn-offline"), Long.toString(warning.id()));
    }

    /** Whether their players have seen the warnings among {@code punishments}; nothing for one from before that was written down. */
    public static CompletableFuture<Map<Long, NoticeReceipt>> receipts(ServiceRegistry services, Collection<Punishment> punishments) {
        List<Long> warnings = punishments.stream().filter(punishment -> punishment.type() == PunishmentType.WARN).map(Punishment::id).toList();
        return services == null || warnings.isEmpty() ? CompletableFuture.completedFuture(Map.of())
                : services.get(PlayerNotices.class).map(notices -> notices.receipts(KIND, warnings))
                        .orElseGet(() -> CompletableFuture.completedFuture(Map.of()));
    }

    /** {@code receipt} for staff, below {@code key}; empty if there is nothing to say - one that was lifted unseen need not be seen any more. */
    public static String describe(NoticeReceipt receipt, Punishment warning, String key, MessageService messages, SettingsService settings) {
        return describe(receipt, warning, key, messages, time -> ModerationFormat.instant(time, settings));
    }

    /** @param when how a time is written where this is shown */
    public static String describe(NoticeReceipt receipt, Punishment warning, String key, MessageService messages, Function<Instant, String> when) {
        if (receipt == null || !receipt.seen() && !warning.isActiveAt(Instant.now())) {
            return "";
        }
        if (!receipt.seen()) {
            return messages.get(MessageKey.of(key + ".waiting"));
        }
        return receipt.confirmed()
                ? messages.get(MessageKey.of(key + ".confirmed"), when.apply(receipt.confirmedAt()))
                : messages.get(MessageKey.of(key + ".shown"), when.apply(receipt.seenAt()));
    }
}
