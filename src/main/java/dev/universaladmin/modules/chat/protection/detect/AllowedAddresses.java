package dev.universaladmin.modules.chat.protection.detect;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * The addresses players may post: {@code example.com} also covers
 * {@code play.example.com} and every page below it, {@code
 * discord.gg/myserver} only that invite, and an IP address only itself.
 */
public final class AllowedAddresses {

    public static final AllowedAddresses NONE = new AllowedAddresses(List.of());

    private record Entry(String host, String path) {
    }

    private final List<Entry> entries;

    private AllowedAddresses(List<Entry> entries) {
        this.entries = List.copyOf(entries);
    }

    /** Reads the entries as an owner writes them - with or without {@code https://}, {@code www.}, a port or a final slash. */
    public static AllowedAddresses of(Collection<String> lines) {
        List<Entry> entries = new ArrayList<>();
        for (String line : lines) {
            String address = FoldedText.fold(line).strip();
            int scheme = address.indexOf("://");
            if (scheme >= 0) {
                address = address.substring(scheme + 3);
            }
            if (address.startsWith("*.")) {
                address = address.substring(2);
            }
            if (address.startsWith("www.")) {
                address = address.substring(4);
            }
            int slash = address.indexOf('/');
            String host = slash < 0 ? address : address.substring(0, slash);
            String path = slash < 0 ? "" : withoutFinalSlash(address.substring(slash));
            int port = host.indexOf(':');
            host = port < 0 ? host : host.substring(0, port);
            if (!host.isEmpty()) {
                entries.add(new Entry(host, path));
            }
        }
        return new AllowedAddresses(entries);
    }

    /**
     * @param host folded, e.g. {@code play.example.com}
     * @param path folded, with its slash, or empty
     */
    boolean covers(String host, String path) {
        for (Entry entry : entries) {
            boolean sameHost = host.equals(entry.host()) || host.endsWith("." + entry.host());
            if (sameHost && (entry.path().isEmpty() || samePath(entry.path(), path))) {
                return true;
            }
        }
        return false;
    }

    private static boolean samePath(String allowed, String path) {
        if (!path.startsWith(allowed)) {
            return false;
        }
        // "/myserver" is not "/myserver2"; what follows a sentence's end is not part of the address.
        return path.length() == allowed.length() || !Character.isLetterOrDigit(path.charAt(allowed.length()));
    }

    private static String withoutFinalSlash(String path) {
        return path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    }
}
