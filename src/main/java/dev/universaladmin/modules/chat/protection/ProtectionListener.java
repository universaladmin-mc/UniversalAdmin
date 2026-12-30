package dev.universaladmin.modules.chat.protection;

import com.destroystokyo.paper.ClientOption;
import dev.universaladmin.command.Arguments;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.chat.ChatListener;
import dev.universaladmin.modules.chat.ChatService;
import dev.universaladmin.modules.chat.protection.detect.Effort;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.status.PlayerStatus;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.block.Sign;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Brings everything players write to {@link ChatProtection} and does what it
 * says: leaves the message alone, changes its text, or cancels it and tells
 * the player why.
 *
 * <p>Every check runs at LOW, for three reasons. After the Chat module's own
 * listener, which is registered first at the same priority: staff chat, a
 * locked chat and slow mode have cancelled their messages by then, so they
 * are neither checked nor counted. Before plugins that format the chat or
 * send it elsewhere (Discord, usually NORMAL and later), so none of them gets
 * the text that was replaced. And before the mute checks at HIGH, which may
 * ask the database - what they will stop is recognised here from memory and
 * left to them: nobody receives it, so it is no violation either. The anvil
 * needs no such check, a muted player gets no renamed item out of it.
 *
 * <p>A chat message is only touched if a rule changed it. An unchanged one
 * keeps its signature; a changed one is shown as changed by the server - see
 * {@link #onDelivery} for the exception.
 */
public final class ProtectionListener implements Listener {

    private static final int ANVIL_RESULT = 2;
    private static final Set<ProtectionRule> ABOUT_THE_TEXT = Set.copyOf(EnumSet.complementOf(
            EnumSet.of(ProtectionRule.FLOOD, ProtectionRule.REPEAT)));

    private final ChatProtection protection;
    private final ViolationService violations;
    private final MessageService messages;
    private final SettingsService settings;
    private final ServiceRegistry services;
    private final ChatService chat;

    /** Changed messages whose original nobody else may see, on their way from LOW to MONITOR. */
    private final Set<AsyncChatEvent> hidden = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    /** The command list together with its parsed form; rebuilt when the setting changes. */
    private List<String> commandLines = List.of();
    private CheckedCommands commands = new CheckedCommands(List.of());

    public ProtectionListener(ChatProtection protection, ViolationService violations, MessageService messages, SettingsService settings,
            ServiceRegistry services, ChatService chat) {
        this.protection = protection;
        this.violations = violations;
        this.messages = messages;
        this.settings = settings;
        this.services = services;
        this.chat = chat;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!protection.checks(Surface.CHAT) || muted(status -> status.chatMute(player.getUniqueId()).isPresent())) {
            return;
        }
        String text = MessageComponents.plain(event.message());
        ChatProtection.Verdict verdict = check(player, Surface.CHAT, text, TextBefore.NOTHING);
        if (verdict.blocked()) {
            event.setCancelled(true);
            chat.takeBack(player.getUniqueId());
            explain(player, verdict, text);
        } else if (verdict.changed()) {
            event.message(MessageComponents.apply(event.message(), verdict.edits()));
            if (verdict.hidesOriginal()) {
                hidden.add(event);
            }
        }
    }

    /**
     * A changed message still carries what the player signed: their original
     * text. The client shows it behind its "modified" marker - and instead of
     * the new text to everyone who only wants to see secure chat. Where it
     * must not be read, players get the message as one of the server instead,
     * looking just as the other plugins formatted it. At MONITOR, because
     * only then the format and the viewers are final.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDelivery(AsyncChatEvent event) {
        if (!hidden.remove(event)) {
            return;
        }
        Player writer = event.getPlayer();
        List<Player> viewers = event.viewers().stream().filter(Player.class::isInstance).map(Player.class::cast).toList();
        event.viewers().removeAll(viewers);
        for (Player viewer : viewers) {
            // Who hides what players write would still be shown messages of the server.
            ClientOption.ChatVisibility visibility = viewer.getClientOption(ClientOption.CHAT_VISIBILITY);
            if (visibility != ClientOption.ChatVisibility.HIDDEN && visibility != ClientOption.ChatVisibility.SYSTEM) {
                viewer.sendMessage(event.renderer().render(writer, writer.displayName(), event.message(), viewer));
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!protection.checks(Surface.COMMAND)) {
            return;
        }
        String line = event.getMessage();
        checkedCommands().find(line, ProtectionListener::otherNames).ifPresent(command -> {
            Player player = event.getPlayer();
            if (muted(status -> status.muteBlocksCommand(player.getUniqueId(), line))) {
                return;
            }
            Set<ProtectionRule> exempt = ProtectionPermissions.exemptions(player);
            if (toStaff(player, command.recipient())) {
                exempt.addAll(ABOUT_THE_TEXT);
            }
            ChatProtection.Verdict verdict = check(player, Surface.COMMAND, command.text(), command.recipient(), exempt, TextBefore.NOTHING);
            if (verdict.blocked()) {
                event.setCancelled(true);
                if (ChatListener.isEmote(line)) { // the only command slow mode covers
                    chat.takeBack(player.getUniqueId());
                }
                explain(player, verdict, line);
            } else if (verdict.changed()) {
                event.setMessage(command.prefix() + verdict.text());
            }
        });
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSign(SignChangeEvent event) {
        if (!protection.checks(Surface.SIGN) || muted(status -> status.muteBlocksWriting(event.getPlayer().getUniqueId()))) {
            return;
        }
        List<Component> lines = event.lines();
        // As one text, or an address could be spread over two lines.
        String text = joined(lines);
        TextBefore before = event.getBlock().getState() instanceof Sign sign
                ? new TextBefore(List.of(joined(sign.getSide(event.getSide()).lines()))) : TextBefore.NOTHING;
        ChatProtection.Verdict verdict = check(event.getPlayer(), Surface.SIGN, text, before);
        if (verdict.blocked()) {
            event.setCancelled(true);
            explain(event.getPlayer(), verdict, null);
        } else if (verdict.changed()) {
            String[] changed = verdict.text().split("\n", -1);
            for (int i = 0; i < lines.size() && i < changed.length; i++) {
                if (!changed[i].equals(MessageComponents.plain(lines.get(i)))) {
                    event.line(i, Component.text(changed[i], lines.get(i).style()));
                }
            }
        }
    }

    private static String joined(List<Component> lines) {
        return String.join("\n", lines.stream().map(MessageComponents::plain).toList());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBook(PlayerEditBookEvent event) {
        Player player = event.getPlayer();
        if (!protection.checks(Surface.BOOK) || muted(status -> status.muteBlocksWriting(player.getUniqueId()))) {
            return;
        }
        BookMeta book = event.getNewBookMeta();
        // The title first, then every page.
        List<Component> parts = new ArrayList<>(book.pages());
        parts.addFirst(event.isSigning() && book.title() != null ? book.title() : Component.empty());
        boolean changed = false;
        ChatProtection.Verdict blocked = null;
        // One book is one violation per rule, however many pages are full of it.
        Map<ProtectionRule, ChatProtection.Hit> hits = new EnumMap<>(ProtectionRule.class);
        String found = "";
        // A hundred pages in one go, on the main thread.
        Effort effort = new Effort();
        Set<ProtectionRule> exempt = ProtectionPermissions.exemptions(player);
        Set<String> names = onlineNames(Bukkit.getOnlinePlayers());
        TextBefore before = new TextBefore(event.getPreviousBookMeta().pages().stream().map(MessageComponents::plain).toList());
        for (int i = 0; i < parts.size() && blocked == null; i++) {
            String text = MessageComponents.plain(parts.get(i));
            ChatProtection.Verdict verdict = protection.check(
                    new ChatProtection.Message(player.getUniqueId(), text, Surface.BOOK, exempt, names), before, effort);
            verdict.hits().forEach(hit -> hits.putIfAbsent(hit.rule(), hit));
            found = found.isEmpty() && !verdict.hits().isEmpty() ? text : found;
            if (verdict.blocked()) {
                blocked = verdict;
                found = text;
            } else if (verdict.changed()) {
                parts.set(i, MessageComponents.apply(parts.get(i), verdict.edits()));
                changed = true;
            }
        }
        report(player, Surface.BOOK, found, List.copyOf(hits.values()));
        if (blocked != null) {
            event.setCancelled(true);
            // The client already shows the new text; the server still has the old one.
            player.updateInventory();
            explain(player, blocked, null);
        } else if (changed) {
            if (event.isSigning() && book.title() != null) {
                book.title(parts.getFirst());
            }
            // Page by page: setting all at once needs a newer Paper than 1.21.7.
            for (int page = 1; page < parts.size(); page++) {
                book.page(page, parts.get(page));
            }
            event.setNewBookMeta(book);
        }
    }

    /** Taking the renamed item out of the anvil - before that, the name is still being typed. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onAnvil(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getType() != InventoryType.ANVIL || event.getRawSlot() != ANVIL_RESULT
                || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        ItemStack result = event.getCurrentItem();
        Component name = nameOf(result);
        Component nameBefore = nameOf(event.getView().getTopInventory().getItem(0));
        if (name == null || name.equals(nameBefore)) {
            return;
        }
        ChatProtection.Verdict verdict = check(player, Surface.ANVIL, MessageComponents.plain(name),
                nameBefore == null ? TextBefore.NOTHING : new TextBefore(List.of(MessageComponents.plain(nameBefore))));
        if (verdict.blocked()) {
            event.setCancelled(true);
            explain(player, verdict, null);
        } else if (verdict.changed()) {
            ItemStack renamed = result.clone();
            ItemMeta meta = renamed.getItemMeta();
            meta.displayName(MessageComponents.apply(name, verdict.edits()));
            renamed.setItemMeta(meta);
            event.setCurrentItem(renamed);
        }
    }

    private static Component nameOf(ItemStack item) {
        return item != null && item.hasItemMeta() && item.getItemMeta().hasDisplayName() ? item.getItemMeta().displayName() : null;
    }

    /**
     * Whether a private message goes to somebody who watches over the chat:
     * how else should they hear what somebody else wrote? Not to staff the
     * writer cannot see or knows by another name - that a message gets
     * through would tell who they are.
     */
    private static boolean toStaff(Player writer, String recipient) {
        Player reader = recipient.isEmpty() ? null : Arguments.onlinePlayer(recipient).orElse(null);
        return reader != null && !reader.equals(writer) && ProtectionPermissions.watches(reader) && writer.canSee(reader)
                && PlayerNames.real(reader).equals(reader.getName());
    }

    private ChatProtection.Verdict check(Player player, Surface surface, String text, TextBefore before) {
        return check(player, surface, text, "", ProtectionPermissions.exemptions(player), before);
    }

    private ChatProtection.Verdict check(
            Player player, Surface surface, String text, String recipient, Set<ProtectionRule> exempt, TextBefore before) {
        ChatProtection.Verdict verdict = protection.check(new ChatProtection.Message(player.getUniqueId(), text, surface, recipient,
                exempt, onlineNames(Bukkit.getOnlinePlayers())), before, new Effort());
        report(player, surface, text, verdict.hits());
        return verdict;
    }

    /** What the Moderation module says about the player's mute; {@code false} while it is switched off. */
    private boolean muted(Predicate<PlayerStatus> covers) {
        return services.get(PlayerStatus.class).filter(covers).isPresent();
    }

    private void report(Player player, Surface surface, String text, List<ChatProtection.Hit> hits) {
        if (!hits.isEmpty()) {
            violations.report(new ViolationService.Offender(player.getUniqueId(), PlayerNames.real(player), player.getName()),
                    surface, text, hits);
        }
    }

    /**
     * Both names of nicked players: neither is the writer's fault. Those of
     * Bedrock players also without the sign Floodgate puts before them.
     */
    public static Set<String> onlineNames(Collection<? extends Player> players) {
        Set<String> names = new HashSet<>();
        for (Player player : players) {
            for (String name : List.of(player.getName(), PlayerNames.real(player))) {
                String folded = name.toLowerCase(Locale.ROOT);
                names.add(folded);
                if (folded.length() > 1 && !Character.isLetterOrDigit(folded.charAt(0)) && folded.charAt(0) != '_') {
                    names.add(folded.substring(1));
                }
            }
        }
        return names;
    }

    /** Tells the player why nothing was sent; {@code typed} (if not {@code null}) comes back into the chat box with one click. */
    private void explain(Player player, ChatProtection.Verdict verdict, String typed) {
        ChatProtection.Hit hit = verdict.blockedBy();
        Component reason = ComponentMessages.render(messages.get(player,
                MessageKey.of("chat.protection.rule." + hit.rule().id() + ".blocked"), hit.detail()));
        if (typed != null) {
            reason = reason.append(Component.space()).append(ComponentMessages.render(
                    messages.get(player, MessageKey.of("chat.protection.edit"))).clickEvent(ClickEvent.suggestCommand(typed)));
        }
        player.sendMessage(reason);
    }

    private synchronized CheckedCommands checkedCommands() {
        List<String> lines = settings.get(ProtectionSettings.COMMAND_LIST);
        if (lines != commandLines) {
            commands = new CheckedCommands(lines);
            commandLines = lines;
        }
        return commands;
    }

    /** The own name and the aliases of the command that {@code label} runs. */
    private static List<String> otherNames(String label) {
        Map<String, Command> known = Bukkit.getCommandMap().getKnownCommands();
        Command command = known.get(label);
        if (command == null) {
            return List.of();
        }
        List<String> names = new ArrayList<>(command.getAliases());
        names.add(command.getName());
        return CheckedCommands.bare(names.toArray(String[]::new));
    }
}
