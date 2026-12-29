package dev.universaladmin.notification;

import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.core.id.Key;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** {@link StaffAlerts} over the registered kinds and what everybody chose ({@link AlertChoices}). */
public final class DefaultStaffAlerts implements StaffAlerts {

    private final ServiceRegistry services;
    private final Map<Key, AlertKind> kinds = new LinkedHashMap<>();

    public DefaultStaffAlerts(ServiceRegistry services) {
        this.services = services;
    }

    @Override
    public synchronized void register(AlertKind kind) {
        AlertKind existing = kinds.putIfAbsent(kind.id(), kind);
        if (existing != null) {
            throw new IllegalArgumentException("There already is an alert " + kind.id());
        }
    }

    @Override
    public synchronized void unregister(AlertKind kind) {
        kinds.remove(kind.id(), kind);
    }

    @Override
    public synchronized List<AlertKind> kinds() {
        List<AlertKind> all = new ArrayList<>(kinds.values());
        all.sort(Comparator.comparing(kind -> !kind.id().namespace().equals("core")));
        return all;
    }

    @Override
    public boolean wants(Player player, AlertKind kind) {
        return player.hasPermission(kind.permission().value())
                && services.get(AlertChoices.class).map(choices -> !choices.switchedOff(player.getUniqueId(), kind.id())).orElse(true);
    }

    @Override
    public List<Player> receivers(AlertKind kind) {
        return Bukkit.getOnlinePlayers().stream().filter(player -> wants(player, kind)).map(Player.class::cast).toList();
    }
}
