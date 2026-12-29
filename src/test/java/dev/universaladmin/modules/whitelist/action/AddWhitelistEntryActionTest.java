package dev.universaladmin.modules.whitelist.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.localization.ResultMessages;
import dev.universaladmin.modules.whitelist.WhitelistEntry;
import dev.universaladmin.modules.whitelist.WhitelistScope;
import dev.universaladmin.modules.whitelist.WhitelistService;
import dev.universaladmin.modules.whitelist.WhitelistSource;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

/** Adding somebody while the whitelist is off has no effect - the answer says so instead of leaving them wondering. */
class AddWhitelistEntryActionTest {

    @Test
    void theAnswerSaysWhenTheWhitelistIsOff() {
        String off = answer(WhitelistScope.SERVER, false, null);
        assertTrue(off.startsWith("Mira steht jetzt auf der Whitelist."), off);
        assertTrue(off.endsWith("Gerade können alle beitreten."), off);
        assertEquals("Mira steht jetzt auf der Whitelist.", answer(WhitelistScope.SERVER, true, null));
    }

    @Test
    void soDoesTheOneForTheNetworkAndForATime() {
        assertTrue(answer(WhitelistScope.NETWORK, false, null).contains("Gerade können alle beitreten"));
        String forATime = answer(WhitelistScope.NETWORK, false, Instant.now().plusSeconds(86_400));
        assertTrue(forATime.contains("auf der Netzwerk-Whitelist") && forATime.contains("Gerade können alle beitreten"), forATime);
        assertFalse(answer(WhitelistScope.NETWORK, true, Instant.now().plusSeconds(86_400)).contains("{"));
    }

    private static String answer(WhitelistScope scope, boolean on, Instant expiresAt) {
        UUID mira = UUID.randomUUID();
        WhitelistService service = mock(WhitelistService.class);
        when(service.add(any(), any(), any(), any(), any(), any())).thenReturn(CompletableFuture.completedFuture(new WhitelistEntry(
                mira, "Mira", WhitelistSource.UNIVERSAL_ADMIN, null, "Console", Instant.now(), null, null, expiresAt)));
        String text = ResultMessages.of(RealMessages.load("de_DE"), new AddWhitelistEntryAction(service, scope, () -> on)
                .execute(new ActionContext(Actor.console(), Source.GUI), new AddWhitelistEntryInput(mira, "Mira", null, null, expiresAt)).join(),
                MessageKey.of("command.done"));
        return PlainTextComponentSerializer.plainText().serialize(ComponentMessages.render(text));
    }
}
