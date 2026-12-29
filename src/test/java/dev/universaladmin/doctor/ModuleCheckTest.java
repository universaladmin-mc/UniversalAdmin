package dev.universaladmin.doctor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.doctor.DoctorBootstrap.SwitchedOff;
import dev.universaladmin.health.HealthResult;
import dev.universaladmin.health.HealthStatus;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleDescriptor;
import dev.universaladmin.module.ModuleFailure;
import dev.universaladmin.module.ModuleFailure.Reason;
import dev.universaladmin.module.ModuleId;
import dev.universaladmin.module.ModuleRegistry;
import dev.universaladmin.module.ModuleState;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Why a module did not start - every reason with something to do about it. */
class ModuleCheckTest {

    private static final ModuleId BOT = new ModuleId(Key.of("example", "bot"));
    private static final ModuleId CHAT = ModuleId.core("chat");

    private final ModuleRegistry modules = mock(ModuleRegistry.class);
    private final List<Module> failed = new ArrayList<>();
    private final Map<ModuleId, ModuleFailure> failures = new LinkedHashMap<>();
    private final List<SwitchedOff> switchedOff = new ArrayList<>();

    @BeforeEach
    void theBotDidNotStart() {
        when(modules.get(any())).thenReturn(Optional.empty());
        when(modules.withState(ModuleState.FAILED)).thenReturn(failed);
        Module fine = module(ModuleId.core("server"), "Server");
        when(modules.withState(ModuleState.ENABLED)).thenReturn(List.of(fine));
        failed.add(module(BOT, "Discord bot"));
    }

    private static Module module(ModuleId id, String name) {
        Module module = mock(Module.class);
        when(module.descriptor()).thenReturn(ModuleDescriptor.builder(id, name).build());
        return module;
    }

    private HealthResult run() {
        return new ModuleCheck(modules, () -> failures, () -> switchedOff).run().getFirst();
    }

    private String german(HealthResult result) {
        return DoctorTexts.forViewer(RealMessages.load("de_DE"))
                .text(new DoctorLine(Key.core("modules"), MessageKey.of("doctor.name.modules"), result, true));
    }

    private void because(Reason reason, Set<ModuleId> missing, Throwable error) {
        failures.put(BOT, new ModuleFailure(reason, missing, error));
    }

    @Test
    void whatIsSwitchedOffHasItsNameAndTheOptionToSwitchItOn() {
        because(Reason.DEPENDENCY, Set.of(CHAT), null);
        switchedOff.add(new SwitchedOff(module(CHAT, "Chat").descriptor(), "modules.chat"));
        switchedOff.add(new SwitchedOff(module(ModuleId.core("worlds"), "Worlds").descriptor(), "modules.worlds"));

        assertEquals("Discord bot ist nicht gestartet, weil es Chat braucht und das ausgeschaltet ist."
                + " Setze modules.chat: true in der config.yml und starte dann neu.", german(run()));
    }

    /** The menu calls it by another name than the code in German - and that is the one somebody can look for. */
    @Test
    void aModuleIsCalledWhatTheMenuCallsIt() {
        because(Reason.DEPENDENCY, Set.of(ModuleId.core("moderation")), null);
        Module moderation = module(ModuleId.core("moderation"), "Moderation module");
        when(modules.get(ModuleId.core("moderation"))).thenReturn(Optional.of(moderation));
        String name = RealMessages.load("de_DE").get(MessageKey.of("menu.core.moderation.name"));

        HealthResult result = run();

        assertEquals("doctor.modules.needs-failed", result.message().value());
        assertTrue(german(result).contains("weil es " + name.replaceAll("<[^>]*>", "") + " braucht"), german(result));
    }

    @Test
    void whatIsNotInstalledOnlyHasItsId() {
        because(Reason.DEPENDENCY, Set.of(new ModuleId(Key.of("tickets", "tickets"))), null);

        assertEquals("doctor.modules.needs-unknown", run().message().value());
        assertTrue(german(run()).contains("weil es tickets:tickets braucht"), german(run()));
    }

    /** Vault, a chat plugin: updating UniversalAdmin would not help. */
    @Test
    void aClassOfAnotherPluginIsNoWrongVersion() {
        because(Reason.ERROR, Set.of(), new IllegalStateException(new NoClassDefFoundError("net/milkbowl/vault/economy/Economy")));

        HealthResult result = run();

        assertEquals("doctor.modules.needs-plugin", result.message().value());
        assertTrue(german(result).contains("net.milkbowl.vault.economy.Economy"), german(result));
    }

    @Test
    void whatTheServerOrUniversalAdminDoesNotHaveIsAWrongVersion() {
        for (Throwable error : List.of(new NoClassDefFoundError("dev/universaladmin/health/HealthResult"),
                new NoClassDefFoundError("org/bukkit/entity/CopperGolem"), new NoClassDefFoundError("io/papermc/paper/dialog/Dialog"),
                new NoSuchMethodError("'void dev.universaladmin.gui.GuiPage.open()'"),
                new UnsupportedClassVersionError("dev/example/Bot has been compiled by a more recent version"))) {
            because(Reason.ERROR, Set.of(), error);

            assertEquals("doctor.modules.other-version", run().message().value(), error::toString);
        }
    }

    @Test
    void everythingElseIsAnErrorForItsAuthor() {
        because(Reason.ERROR, Set.of(), new IllegalStateException("token abc"));
        assertEquals("doctor.modules.error", run().message().value());
        assertEquals("IllegalStateException", ((PrivateText) run().arguments().get(1)).inReport());

        because(Reason.ERROR, Set.of(), new NoClassDefFoundError("Could not initialize class dev.example.Config"));
        assertEquals("doctor.modules.error", run().message().value(), "that class is there, it just broke");

        because(Reason.TABLES, Set.of(), new IllegalStateException("Migration failed"));
        assertEquals("doctor.modules.tables", run().message().value());

        failures.clear();
        assertEquals("doctor.modules.unknown", run().message().value());
    }

    @Test
    void whenAllRunThereIsOnlyTheirNumber() {
        failed.clear();

        assertEquals(HealthStatus.OK, run().status());
        assertEquals(List.of(1), run().arguments());
    }
}
