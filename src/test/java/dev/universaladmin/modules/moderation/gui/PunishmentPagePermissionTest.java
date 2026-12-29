package dev.universaladmin.modules.moderation.gui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentType;
import dev.universaladmin.modules.moderation.gui.PunishmentFilter.Kind;
import dev.universaladmin.modules.moderation.gui.PunishmentFilter.Standing;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

/** "Take back a warning" leads into the list of punishments, and is no way to look at all the others. */
class PunishmentPagePermissionTest {

    private static final PlayerRef ANNA = new PlayerRef(UUID.randomUUID(), "Anna");

    private final ModerationGuiContext ctx = mock(ModerationGuiContext.class);
    private final Player reader = mock(Player.class);
    private final Player takesBack = mock(Player.class);

    PunishmentPagePermissionTest() {
        when(reader.hasPermission(ModerationPermissions.VIEW.value())).thenReturn(true);
        when(takesBack.hasPermission(ModerationPermissions.REMOVE_WARN.value())).thenReturn(true);
    }

    @Test
    void whoeverMayOnlyTakeWarningsBackSeesTheOnesOfOnePlayer() {
        assertTrue(PunishmentListPage.warningsForTarget(ctx, ANNA).mayOpen(takesBack));
        assertFalse(PunishmentListPage.forTarget(ctx, ANNA).mayOpen(takesBack));
        assertFalse(new PunishmentListPage(ctx, PunishmentFilter.NONE).mayOpen(takesBack));
        assertFalse(new PunishmentListPage(ctx, PunishmentFilter.NONE.of(Kind.WARNINGS).standing(Standing.IN_FORCE)).mayOpen(takesBack));
        assertTrue(new PunishmentListPage(ctx, PunishmentFilter.NONE).mayOpen(reader));
    }

    @Test
    void andCannotSetItToAnythingElse() {
        PunishmentListPage list = PunishmentListPage.warningsForTarget(ctx, ANNA);

        assertFalse(new PunishmentFilterPage(ctx, list).mayOpen(takesBack));
        assertTrue(new PunishmentFilterPage(ctx, list).mayOpen(reader));
    }

    @Test
    void theOnlyPunishmentsTheyLookAtAreWarnings() {
        assertTrue(page(PunishmentType.WARN).mayOpen(takesBack));
        assertFalse(page(PunishmentType.TEMP_BAN).mayOpen(takesBack));
        assertTrue(page(PunishmentType.TEMP_BAN).mayOpen(reader));
    }

    private PunishmentDetailPage page(PunishmentType type) {
        return new PunishmentDetailPage(ctx, Punishment.issue(type, ANNA.id(), ANNA.name(), null, null, "Console", "spam", null));
    }
}
