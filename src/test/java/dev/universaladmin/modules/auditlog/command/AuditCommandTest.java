package dev.universaladmin.modules.auditlog.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.audit.AuditEvent;
import dev.universaladmin.audit.AuditEventType;
import dev.universaladmin.audit.AuditPage;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.permission.PermissionEvaluator;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.scheduler.ImmediateScheduler;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

class AuditCommandTest {

    private static final Actor ADMIN = Actor.player(UUID.randomUUID(), "Admin", PermissionEvaluator.allowAll());

    @Test
    void anEntryReadsInTheLanguageAndNamesTheActorOnce() {
        String line = lines("de_DE", event("moderation.ban", Map.of("arg.0", "Notch", "arg.1", "<red>Griefing"), "Banned Notch: Griefing"), 1).get(1);

        assertTrue(line.endsWith(" Admin hat Notch gebannt: <red>Griefing"), line);
        assertEquals(line.indexOf("Admin"), line.lastIndexOf("Admin"), line);
    }

    @Test
    void anEntryWithoutASentenceStillNamesTheActor() {
        String line = lines("de_DE", event("something.else", Map.of(), "Did something"), 1).get(1);

        assertTrue(line.endsWith(" Admin: Did something"), line);
    }

    @Test
    void countsAreNotGrouped() {
        String header = lines("en_US", event("something.else", Map.of(), "x"), 123_456).getFirst();

        assertTrue(header.contains("123456"), header);
        assertTrue(header.contains("1/12346"), header);
    }

    private static AuditEvent event(String action, Map<String, Object> metadata, String summary) {
        return AuditEvent.builder(AuditEventType.core(action), ADMIN, Source.GUI, summary).metadata(metadata).build();
    }

    private static List<String> lines(String language, AuditEvent event, long total) {
        AuditService audit = mock(AuditService.class);
        when(audit.query(any())).thenReturn(CompletableFuture.completedFuture(new AuditPage(List.of(event), 0, 10, total)));
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);
        CommandInvocation invocation = new CommandInvocation(console, Actor.console(), "admin audit", List.of(),
                new CommandInvocation.CommandEnvironment(RealMessages.load(language), mock(ActionExecutor.class), new ImmediateScheduler(),
                        Logger.getAnonymousLogger()));
        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            new AuditCommand(audit, PermissionNode.core("audit.view")).execute(invocation);
        }

        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        verify(console, atLeastOnce()).sendMessage(sent.capture());
        return sent.getAllValues().stream().map(PlainTextComponentSerializer.plainText()::serialize).toList();
    }
}
