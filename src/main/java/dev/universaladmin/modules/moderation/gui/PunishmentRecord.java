package dev.universaladmin.modules.moderation.gui;

import dev.universaladmin.gui.GuiLore;
import dev.universaladmin.gui.PlayerRecord;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.Durations;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentService;
import dev.universaladmin.modules.moderation.PunishmentType;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/** {@link PlayerRecord} from the punishments: the hardest one in force, the others below it. */
public final class PunishmentRecord implements PlayerRecord {

    private final ModerationGuiContext ctx;

    public PunishmentRecord(ModerationGuiContext ctx) {
        this.ctx = ctx;
    }

    @Override
    public boolean visibleTo(Player viewer) {
        return viewer.hasPermission(ModerationPermissions.VIEW.value());
    }

    @Override
    public CompletableFuture<Supplier<Standing>> of(UUID playerId) {
        return ctx.punishmentService().inForce(playerId, Set.of(PunishmentType.values())).thenApply(
                inForce -> () -> standing(inForce, ctx.messages(), Instant.now()));
    }

    static Standing standing(List<Punishment> inForce, MessageService messages, Instant now) {
        List<Component> lines = new ArrayList<>();
        for (Punishment punishment : inForce) {
            lines.addAll(GuiLore.wrap(text(messages, "moderation.gui.moderate.lift-lore", PunishmentTexts.name(punishment, messages),
                    PunishmentTexts.reason(punishment, messages), punishment.actorName())));
        }
        Optional<Punishment> ban = longest(inForce, punishment -> PunishmentService.BANS.contains(punishment.type()));
        Optional<Punishment> mute = longest(inForce, Punishment::isMute);
        if (ban.isPresent() || mute.isPresent()) {
            Punishment hardest = ban.or(() -> mute).get();
            String key = "moderation.gui.record." + (ban.isPresent() ? "banned" : "muted");
            return new Standing(hardest.permanent() ? text(messages, key + "-for-ever")
                    : text(messages, key, Durations.brief(messages, Duration.between(now, hardest.expiresAt()))), true, lines);
        }
        if (inForce.stream().anyMatch(punishment -> punishment.type() == PunishmentType.FREEZE)) {
            return new Standing(text(messages, "moderation.gui.record.frozen"), true, lines);
        }
        long warnings = inForce.stream().filter(punishment -> punishment.type() == PunishmentType.WARN).count();
        return new Standing(warnings > 0 ? text(messages, "moderation.gui.record.warned", warnings) : text(messages, "moderation.gui.record.clean"), false, lines);
    }

    /** With several bans the player is back when the last one is over. */
    private static Optional<Punishment> longest(List<Punishment> inForce, Predicate<Punishment> which) {
        return inForce.stream().filter(which)
                .max((a, b) -> a.permanent() ? (b.permanent() ? 0 : 1) : b.permanent() ? -1 : a.expiresAt().compareTo(b.expiresAt()));
    }

    private static Component text(MessageService messages, String key, Object... args) {
        return ComponentMessages.render(messages.get(MessageKey.of(key), args));
    }
}
