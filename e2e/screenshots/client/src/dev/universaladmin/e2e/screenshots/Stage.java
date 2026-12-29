package dev.universaladmin.e2e.screenshots;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.main.Main;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import org.lwjgl.sdl.SDLVideo;

/**
 * Starts the real client and does what it is told on the standard input: one JSON object per line, answered by one line
 * with the same {@code id}. The mouse is the client's own idea of where it is - the one of this computer is not touched.
 */
public final class Stage {

    /** Mouse buttons are counted like SDL does. */
    private static final int LEFT = 1;

    /** The real one: the game replaces {@code System.out}. */
    private static final OutputStream ANSWERS = new FileOutputStream(FileDescriptor.out);

    private Stage() {
    }

    public static void main(String[] args) {
        // Everything else that is printed goes to the log.
        System.setOut(System.err);
        listenAsMod();
        Main.main(args);
    }

    /** With mods, Fabric Loader starts the client and calls this (fabric.mod.json). */
    public static void listenAsMod() {
        Thread listener = new Thread(Stage::listen, "Stage");
        listener.setDaemon(true);
        listener.start();
    }

    private static void listen() {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                JsonObject order = JsonParser.parseString(line).getAsJsonObject();
                JsonObject answer = new JsonObject();
                try {
                    answer = obey(order);
                } catch (Exception | LinkageError e) {
                    e.printStackTrace();
                    answer.addProperty("error", e.toString());
                }
                answer.add("id", order.get("id"));
                // In one piece: the log of the game may use the same stream.
                ANSWERS.write(("stage " + answer + "\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        // Whoever gave the orders is gone.
        Runtime.getRuntime().halt(0);
    }

    private static JsonObject obey(JsonObject order) throws Exception {
        Minecraft client = Minecraft.getInstance();
        String what = order.get("do").getAsString();
        if (client == null) {
            JsonObject answer = new JsonObject();
            answer.addProperty("loading", true);
            return answer;
        }
        if (what.equals("shot")) {
            return shot(client, Path.of(order.get("file").getAsString()));
        }
        if (what.equals("item")) {
            // For looking into a slot while working on a picture.
            return onItsThread(client, () -> {
                JsonObject answer = new JsonObject();
                AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) client.gui.screen();
                answer.addProperty("components", screen.getMenu().slots.get(order.get("slot").getAsInt()).getItem().getComponentsPatch().toString());
                return answer;
            });
        }
        if (what.equals("list")) {
            // What the client sorts the list of players by.
            return onItsThread(client, () -> {
                JsonObject answer = new JsonObject();
                for (PlayerInfo player : client.getConnection().getListedOnlinePlayers()) {
                    answer.addProperty(player.getProfile().name(), player.getTabListOrder() + " " + player.getGameMode().getName() + " "
                            + (player.getTeam() == null ? "-" : player.getTeam().getName()));
                }
                return answer;
            });
        }
        return onItsThread(client, () -> {
            switch (what) {
                case "state" -> { }
                case "point" -> point(client, order);
                case "click" -> click(client, order);
                case "type" -> type(client.gui.screen(), order.get("field").getAsInt(), order.get("text").getAsString());
                case "write" -> order.get("text").getAsString().chars().forEach(letter -> client.gui.screen().charTyped(new CharacterEvent(letter)));
                case "chat" -> client.gui.setScreen(new ChatScreen(order.has("text") ? order.get("text").getAsString() : "", false));
                case "close" -> {
                    if (client.gui.screen() != null) {
                        client.gui.screen().onClose();
                    }
                }
                case "slot" -> client.player.getInventory().setSelectedSlot(order.get("slot").getAsInt());
                case "hud" -> hud(client, order.get("shown").getAsBoolean());
                case "talk" -> talk();
                case "join" -> join(client, order.get("address").getAsString());
                case "servers" -> servers(client, order.get("name").getAsString(), order.get("address").getAsString());
                case "players" -> players(client, order.get("shown").getAsBoolean());
                case "clear-chat" -> client.gui.hud.getChat().clearMessages(true);
                default -> throw new IllegalArgumentException(what);
            }
            client.gui.toastManager().clear();
            return state(client);
        });
    }

    private interface Task {
        JsonObject run() throws Exception;
    }

    private static JsonObject onItsThread(Minecraft client, Task task) throws Exception {
        CompletableFuture<JsonObject> done = new CompletableFuture<>();
        client.execute(() -> {
            try {
                done.complete(task.run());
            } catch (Exception | LinkageError e) {
                done.completeExceptionally(e);
            }
        });
        return done.get(60, TimeUnit.SECONDS);
    }

    // --- What is there -------------------------------------------------------------

    private static JsonObject state(Minecraft client) {
        JsonObject state = new JsonObject();
        state.addProperty("ready", client.isGameLoadFinished() && client.player != null && client.level != null);
        state.addProperty("width", client.getWindow().getWidth());
        state.addProperty("height", client.getWindow().getHeight());
        state.addProperty("scale", client.getWindow().getGuiScale());
        state.addProperty("fps", client.getFps());
        long flags = SDLVideo.SDL_GetWindowFlags(client.getWindow().handle());
        state.addProperty("hidden", (flags & SDLVideo.SDL_WINDOW_HIDDEN) != 0);
        state.addProperty("focused", (flags & SDLVideo.SDL_WINDOW_INPUT_FOCUS) != 0);
        if (client.level != null) {
            state.addProperty("chunks", client.level.getChunkSource().getLoadedChunksCount());
        }
        Screen screen = client.gui.screen();
        if (screen == null) {
            return state;
        }
        state.addProperty("screen", screen.getClass().getSimpleName());
        state.addProperty("title", screen.getTitle().getString());
        if (screen instanceof AbstractContainerScreen<?> container) {
            JsonObject slots = new JsonObject();
            // Panes that only fill or colour a row have names, too.
            JsonArray panes = new JsonArray();
            for (Slot slot : container.getMenu().slots) {
                if (slot.hasItem()) {
                    slots.addProperty(String.valueOf(slot.index), slot.getItem().getHoverName().getString());
                    if (slot.getItem().getItem().toString().endsWith("_stained_glass_pane")) {
                        panes.add(slot.index);
                    }
                }
            }
            state.add("slots", slots);
            state.add("panes", panes);
        }
        if (screen instanceof JoinMultiplayerScreen list && list.getServers().size() > 0) {
            // Whether the server has answered.
            ServerData server = list.getServers().get(0);
            state.addProperty("server", server.state().name());
        }
        JsonArray widgets = new JsonArray();
        widgets(screen, widget -> {
            JsonObject entry = new JsonObject();
            entry.addProperty("kind", widget.getClass().getSimpleName());
            entry.addProperty("text", widget instanceof EditBox box ? box.getValue() : widget.getMessage().getString());
            entry.addProperty("x", widget.getX() + widget.getWidth() / 2);
            entry.addProperty("y", widget.getY() + widget.getHeight() / 2);
            widgets.add(entry);
        });
        state.add("widgets", widgets);
        return state;
    }

    private static void widgets(ContainerEventHandler parent, java.util.function.Consumer<AbstractWidget> action) {
        for (GuiEventListener child : parent.children()) {
            if (child instanceof ContainerEventHandler container) {
                widgets(container, action);
            }
            if (child instanceof AbstractWidget widget) {
                action.accept(widget);
            }
        }
    }

    // --- Doing something ------------------------------------------------------------

    /** Puts the mouse on a slot or on a place of the scaled screen. */
    private static void point(Minecraft client, JsonObject where) throws ReflectiveOperationException {
        double x;
        double y;
        if (where.has("slot")) {
            AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) client.gui.screen();
            Slot slot = screen.getMenu().slots.get(where.get("slot").getAsInt());
            x = number(AbstractContainerScreen.class, screen, "leftPos") + slot.x + 8 + (where.has("aside") ? where.get("aside").getAsInt() : 0);
            y = number(AbstractContainerScreen.class, screen, "topPos") + slot.y + 8;
        } else {
            x = where.get("x").getAsDouble();
            y = where.get("y").getAsDouble();
        }
        set(client.mouseHandler, "xpos", x * client.getWindow().getWidth() / client.getWindow().getGuiScaledWidth());
        set(client.mouseHandler, "ypos", y * client.getWindow().getHeight() / client.getWindow().getGuiScaledHeight());
    }

    private static void click(Minecraft client, JsonObject where) throws ReflectiveOperationException {
        point(client, where);
        Screen screen = client.gui.screen();
        double x = client.mouseHandler.getScaledXPos(client.getWindow());
        double y = client.mouseHandler.getScaledYPos(client.getWindow());
        MouseButtonEvent event = new MouseButtonEvent(x, y, new MouseButtonInfo(where.has("button") ? where.get("button").getAsInt() : LEFT, 0));
        screen.mouseClicked(event, false);
        screen.mouseReleased(event);
    }

    /** Hotbar, hand and names, as with F1. */
    private static void hud(Minecraft client, boolean shown) {
        if (client.gui.hud.isHidden() == shown) {
            client.gui.hud.toggle();
        }
    }

    /** The list of players, as long as Tab is held down. */
    private static void players(Minecraft client, boolean shown) throws ReflectiveOperationException {
        // With the faces, as on every server that asks Mojang who somebody is.
        if (client.getConnection() != null) {
            Field online = ClientPacketListener.class.getDeclaredField("onlineMode");
            online.setAccessible(true);
            online.setBoolean(client.getConnection(), true);
        }
        client.options.keyPlayerList.setDown(shown);
    }

    private static void leave(Minecraft client) {
        if (client.level != null) {
            client.level.disconnect(Component.literal(""));
            client.disconnect(new TitleScreen(), false);
        }
    }

    /** Joins the server, as with a click in the list. */
    private static void join(Minecraft client, String address) {
        leave(client);
        ConnectScreen.startConnecting(new JoinMultiplayerScreen(new TitleScreen()), client, ServerAddress.parseString(address),
                new ServerData("Server", address, ServerData.Type.OTHER), false, null);
    }

    /** Leaves the server and opens the list of servers, with only this one in it. */
    private static void servers(Minecraft client, String name, String address) {
        leave(client);
        ServerList servers = new ServerList(client);
        servers.load();
        while (servers.size() > 0) {
            servers.remove(servers.get(0));
        }
        servers.add(new ServerData(name, address, ServerData.Type.OTHER), false);
        servers.save();
        client.gui.setScreen(new JoinMultiplayerScreen(new TitleScreen()));
    }

    /** Half a second of silence through the voice chat mod: what it sends while somebody talks. */
    private static void talk() throws ReflectiveOperationException {
        String mod = "de.maxhenkel.voicechat.voice.";
        Class<?> packet = Class.forName(mod + "common.Packet");
        Class<?> message = Class.forName(mod + "common.NetworkMessage");
        Object voice = Class.forName(mod + "client.ClientManager").getMethod("getClient").invoke(null);
        Object connection = voice.getClass().getMethod("getConnection").invoke(voice);
        byte[] silence = {(byte) 0xf8, (byte) 0xff, (byte) 0xfe};
        for (long number = 0; number < 25; number++) {
            Object microphone = Class.forName(mod + "common.MicPacket").getConstructor(byte[].class, boolean.class, long.class).newInstance(silence, false, number);
            connection.getClass().getMethod("sendToServer", message).invoke(connection, message.getConstructor(packet).newInstance(microphone));
        }
    }

    private static void type(Screen screen, int field, String text) {
        int[] number = {0};
        widgets(screen, widget -> {
            if (widget instanceof EditBox box && number[0]++ == field) {
                box.setValue(text);
            }
        });
    }

    private static int number(Class<?> type, Object of, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.getInt(of);
    }

    private static void set(MouseHandler mouse, String name, double value) throws ReflectiveOperationException {
        Field field = MouseHandler.class.getDeclaredField(name);
        field.setAccessible(true);
        field.setDouble(mouse, value);
    }

    /** Saves the frame that was drawn last, as F2 does. */
    private static JsonObject shot(Minecraft client, Path file) throws Exception {
        Files.createDirectories(file.getParent());
        CompletableFuture<JsonObject> done = new CompletableFuture<>();
        client.execute(() -> Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                image.writeToFile(file);
                JsonObject answer = new JsonObject();
                answer.addProperty("width", image.getWidth());
                answer.addProperty("height", image.getHeight());
                done.complete(answer);
            } catch (Exception e) {
                done.completeExceptionally(e);
            }
        }));
        return done.get(60, TimeUnit.SECONDS);
    }
}
