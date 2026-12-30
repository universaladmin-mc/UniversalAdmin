package dev.universaladmin.command;

import static dev.universaladmin.core.NickedPlayer.NICK;
import static dev.universaladmin.core.NickedPlayer.REAL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.scheduler.ImmediateScheduler;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class CommandInvocationTest {

    private final NickedPlayer server = new NickedPlayer();

    @AfterEach
    void close() {
        server.close();
    }

    private CommandInvocation typed(Player sender, String name) {
        return new CommandInvocation(sender, server.actor(sender), "history", List.of(name),
                new CommandInvocation.CommandEnvironment(RealMessages.load("en_US"), null, new ImmediateScheduler(), Logger.getAnonymousLogger()));
    }

    @Test
    void whatACommandRunsKnowsTheNameThatWasTyped() {
        CommandInvocation invocation = typed(server.aide, "juniper_v");
        assertNull(invocation.actionContext().asked());

        assertTrue(invocation.knownPlayer(0).isPresent());

        assertEquals(server.byRealName(), invocation.actionContext().asked());
        assertEquals(REAL, invocation.actionContext().nameFor(server.id, REAL));
        assertTrue(typed(server.aide, REAL).onlinePlayer(0).isEmpty());
        assertTrue(typed(server.aide, NICK).onlinePlayer(0).isPresent());
        assertTrue(typed(server.lead, REAL).onlinePlayer(0).isPresent());
    }

    /** Whoever was kicked or banned is gone, and staff know nothing but the nick to look up what it was for. */
    @Test
    void whoLeftIsFoundByTheNick() {
        server.left();
        List<PlayerRef> found = new ArrayList<>();
        CommandInvocation invocation = typed(server.aide, "thistle");

        invocation.withPlayer(0, found::add);

        assertEquals(List.of(server.byNick()), found);
        assertEquals(NICK, invocation.actionContext().nameFor(server.id, REAL));
        verify(server.aide, never()).sendMessage(any(Component.class));
    }
}
