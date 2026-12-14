package emberforge.keyall;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Gives keys and, when a player's inventory is full, drops the key on top of them so
 * only that player can pick it up.
 */
final class KeyDrops implements Listener {

    /** Items spawned this close to the player while their key commands run count as their key. */
    private static final double CATCH_RADIUS_SQUARED = 4 * 4;

    private final NamespacedKey ownerKey;
    private Player capturing;
    private final List<Item> captured = new ArrayList<>();

    KeyDrops(Plugin plugin) {
        this.ownerKey = new NamespacedKey(plugin, "owner");
    }

    /**
     * Runs a player's key commands. Returns true when a key had to be dropped at their feet.
     *
     * @param dropWhenFull when false, the commands just run as they are
     */
    boolean give(Player player, List<String> commands, boolean dropWhenFull, CommandRunner runner) {
        if (!dropWhenFull) {
            runner.run(commands);
            return false;
        }
        PlayerInventory inventory = player.getInventory();
        // A full inventory gets one slot emptied for the moment, so the key lands there
        // and can be taken back out and dropped. The item in that slot is put back after.
        int slot = -1;
        ItemStack kept = null;
        if (inventory.firstEmpty() == -1) {
            slot = inventory.getStorageContents().length - 1;
            kept = inventory.getItem(slot);
            inventory.setItem(slot, null);
        }
        List<ItemStack> toDrop = new ArrayList<>();
        List<Item> spawned;
        capturing = player;
        captured.clear();
        try {
            runner.run(commands);
        } finally {
            capturing = null;
            spawned = new ArrayList<>(captured);
            captured.clear();
            if (slot >= 0) {
                ItemStack landed = inventory.getItem(slot);
                if (landed != null && !landed.getType().isAir()) {
                    toDrop.add(landed.clone());
                }
                inventory.setItem(slot, kept);
            }
        }
        // Anything the crate plugin dropped by itself while giving the key.
        for (Item item : spawned) {
            if (item.isValid()) {
                protect(item, player);
            }
        }
        World world = player.getWorld();
        Location at = player.getLocation();
        for (ItemStack stack : toDrop) {
            protect(world.dropItem(at, stack), player);
        }
        return !spawned.isEmpty() || !toDrop.isEmpty();
    }

    private void protect(Item item, Player owner) {
        item.teleport(owner.getLocation());
        item.setVelocity(new Vector());
        item.setOwner(owner.getUniqueId());
        item.setCanMobPickup(false);
        item.setInvulnerable(true);
        item.setUnlimitedLifetime(true);
        item.setPickupDelay(0);
        item.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING, owner.getUniqueId().toString());
    }

    private UUID ownerOf(Item item) {
        String value = item.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(ItemSpawnEvent event) {
        Player player = capturing;
        if (player == null) {
            return;
        }
        Item item = event.getEntity();
        if (item.getWorld().equals(player.getWorld())
                && item.getLocation().distanceSquared(player.getLocation()) <= CATCH_RADIUS_SQUARED) {
            captured.add(item);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        UUID owner = ownerOf(event.getItem());
        if (owner != null && !owner.equals(event.getEntity().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onHopper(InventoryPickupItemEvent event) {
        if (ownerOf(event.getItem()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onMerge(ItemMergeEvent event) {
        // A merged item could lose its owner, so a protected key never merges.
        if (ownerOf(event.getEntity()) != null || ownerOf(event.getTarget()) != null) {
            event.setCancelled(true);
        }
    }

    @FunctionalInterface
    interface CommandRunner {
        void run(List<String> commands);
    }
}
