package dev.universaladmin.module;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.ActorType;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.login.LoginGuard;
import dev.universaladmin.modules.moderation.ModerationModule;
import dev.universaladmin.punishment.TemplatePunisher;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingRegistry;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

/** What the chat protection gets from the Moderation module when it wants somebody punished whom a guard protects. */
class AutomaticPunishmentTest {

    private static final UUID MODERATOR = UUID.randomUUID();

    @TempDir
    private Path dataFolder;
    private final AuditService audit = mock(AuditService.class);
    private final ServiceRegistry services = new ServiceRegistry();

    private UniversalAdmin platform() {
        ActionRegistry actions = new ActionRegistry();
        ActionExecutor running = new ActionExecutor(actions, audit, Logger.getAnonymousLogger());
        SettingRegistry settings = new SettingRegistry();
        CoreSettings.registerAll(settings);
        services.register(LoginGuard.class, mock(LoginGuard.class));
        UniversalAdmin platform = mock(UniversalAdmin.class, RETURNS_DEEP_STUBS);
        when(platform.actions()).thenReturn(actions);
        when(platform.actionExecutor()).thenReturn(running);
        when(platform.services()).thenReturn(services);
        when(platform.settingRegistry()).thenReturn(settings);
        when(platform.settings().get(any())).thenAnswer(call -> settings.get(call.<SettingKey<Object>>getArgument(0))
                .map(SettingDefinition::defaultValue).orElse(null));
        // NamespacedKey asks for the name or, on newer versions, for the namespace.
        Plugin plugin = mock(Plugin.class, call -> call.getMethod().getReturnType() == String.class
                ? "universaladmin" : RETURNS_DEEP_STUBS.answer(call));
        when(plugin.getDataFolder()).thenReturn(dataFolder.toFile());
        when(plugin.getDataPath()).thenReturn(dataFolder);
        when(platform.plugin()).thenReturn(plugin);
        when(platform.logger()).thenReturn(Logger.getAnonymousLogger());
        when(audit.record(any())).thenReturn(CompletableFuture.completedFuture(null));
        return platform;
    }

    @Test
    void aGuardIsAskedAsForAPersonAndItsObjectionCounts() {
        List<Actor> asked = new ArrayList<>();
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            UniversalAdmin platform = platform();
            new ModerationModule().onEnable(ModuleContext.of(ModerationModule.ID, platform));
            platform.actionExecutor().addGuard((context, action, player) -> {
                asked.add(context.actor());
                return MODERATOR.equals(player.playerId())
                        ? Optional.of(ValidationError.of(ActionResult.FailureReason.NOT_PERMITTED, MessageKey.of("ranks.too-high")))
                        : Optional.empty();
            });

            ActionResult<?> result = services.require(TemplatePunisher.class).punish("Chat protection", MODERATOR, "spam", null).join();

            ActionResult.Failure<?> refused = assertInstanceOf(ActionResult.Failure.class, result);
            assertEquals(ActionResult.FailureReason.NOT_PERMITTED, refused.reason());
        }
        assertEquals(1, asked.size());
        assertEquals(ActorType.AUTOMATIC, asked.getFirst().type());
        assertEquals("Chat protection", asked.getFirst().displayName());
    }
}
