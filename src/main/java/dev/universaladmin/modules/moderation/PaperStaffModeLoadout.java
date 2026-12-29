package dev.universaladmin.modules.moderation;

import dev.universaladmin.player.SoftLanding;
import dev.universaladmin.settings.SettingsService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

/** {@link StaffModeLoadout} on a real player. */
final class PaperStaffModeLoadout implements StaffModeLoadout {

    /** The snapshot given back last, by its creation time, in the player's own data. */
    static final NamespacedKey GIVEN_BACK = NamespacedKey.fromString("universaladmin:staff-snapshot-returned");

    /** Combined snapshot array layout: 36 storage + helmet, chestplate, leggings, boots, offhand. */
    private static final int EQUIPMENT_SLOTS = 5;

    private final StaffToolItems toolItems;
    private final SettingsService settings;

    PaperStaffModeLoadout(StaffToolItems toolItems, SettingsService settings) {
        this.toolItems = toolItems;
        this.settings = settings;
    }

    @Override
    public StaffModeSnapshot capture(Player player) {
        byte[] data = ItemStack.serializeItemsAsBytes(combinedContents(player.getInventory()));
        // Milliseconds are what the database keeps - the creation time identifies the snapshot.
        return new StaffModeSnapshot(
                player.getUniqueId(), data, player.getGameMode(), player.getExp(), player.getLevel(),
                player.getAllowFlight(), player.isFlying(), Instant.now().truncatedTo(ChronoUnit.MILLIS));
    }

    @Override
    public boolean unchanged(Player player, StaffModeSnapshot snapshot) {
        if (player.getGameMode() != snapshot.gameMode() || player.getLevel() != snapshot.level()
                || Float.compare(player.getExp(), snapshot.experience()) != 0) {
            return false;
        }
        ItemStack[] now = combinedContents(player.getInventory());
        return Arrays.equals(ItemStack.serializeItemsAsBytes(now), snapshot.inventoryData())
                || sameItems(now, ItemStack.deserializeItemsFromBytes(snapshot.inventoryData()));
    }

    private static boolean sameItems(ItemStack[] first, ItemStack[] second) {
        if (first.length != second.length) {
            return false;
        }
        for (int i = 0; i < first.length; i++) {
            if (empty(first[i]) ? !empty(second[i]) : !first[i].equals(second[i])) {
                return false;
            }
        }
        return true;
    }

    private static boolean empty(ItemStack item) {
        return item == null || item.isEmpty();
    }

    @Override
    public void equip(Player player) {
        PlayerInventory inventory = player.getInventory();
        inventory.clear();
        inventory.setHelmet(null);
        inventory.setChestplate(null);
        inventory.setLeggings(null);
        inventory.setBoots(null);
        inventory.setItemInOffHand(null);
        toolItems.giveKit(player);
        allowFlight(player);
    }

    @Override
    public void allowFlight(Player player) {
        if (settings.get(ModerationSettings.STAFFMODE_AUTO_FLY)) {
            player.setAllowFlight(true);
            player.setFlying(true);
        }
    }

    @Override
    public void giveBack(Player player, StaffModeSnapshot snapshot) {
        ItemStack[] combined = ItemStack.deserializeItemsFromBytes(snapshot.inventoryData());
        int storageLength = combined.length - EQUIPMENT_SLOTS;
        PlayerInventory inventory = player.getInventory();
        inventory.clear();
        inventory.setStorageContents(Arrays.copyOfRange(combined, 0, storageLength));
        inventory.setHelmet(combined[storageLength]);
        inventory.setChestplate(combined[storageLength + 1]);
        inventory.setLeggings(combined[storageLength + 2]);
        inventory.setBoots(combined[storageLength + 3]);
        inventory.setItemInOffHand(combined[storageLength + 4]);
        markGivenBack(player, snapshot);

        player.setExp(snapshot.experience());
        player.setLevel(snapshot.level());
        SoftLanding.after(player, () -> {
            player.setGameMode(snapshot.gameMode());
            player.setAllowFlight(snapshot.allowFlight());
            player.setFlying(snapshot.allowFlight() && snapshot.flying());
        });
    }

    @Override
    public void markGivenBack(Player player, StaffModeSnapshot snapshot) {
        player.getPersistentDataContainer().set(GIVEN_BACK, PersistentDataType.LONG, snapshot.createdAt().toEpochMilli());
    }

    @Override
    public boolean givenBack(Player player, StaffModeSnapshot snapshot) {
        Long last = player.getPersistentDataContainer().get(GIVEN_BACK, PersistentDataType.LONG);
        return last != null && last == snapshot.createdAt().toEpochMilli();
    }

    private static ItemStack[] combinedContents(PlayerInventory inventory) {
        ItemStack[] storage = inventory.getStorageContents();
        ItemStack[] combined = new ItemStack[storage.length + EQUIPMENT_SLOTS];
        System.arraycopy(storage, 0, combined, 0, storage.length);
        combined[storage.length] = inventory.getHelmet();
        combined[storage.length + 1] = inventory.getChestplate();
        combined[storage.length + 2] = inventory.getLeggings();
        combined[storage.length + 3] = inventory.getBoots();
        combined[storage.length + 4] = inventory.getItemInOffHand();
        return combined;
    }
}
