package emberforge.endReset;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.ItemMeta;

public final class EggScanner {
    /** One egg location. {@code location} is where to teleport (may be null), {@code holder} the player who has it (may be null). */
    public record Found(String text, Location location, String holder) {
        @Override
        public String toString() {
            return text;
        }
    }

    private EggScanner() {
    }

    public static List<Found> scanEverything(boolean remove) {
        List<Found> found = new ArrayList<>();

        for (Player player : Bukkit.getOnlinePlayers()) {
            found.addAll(scanPlayer(player, remove));
        }

        for (World world : Bukkit.getWorlds()) {
            scanWorld(world, remove, found);
        }

        return found;
    }

    public static List<Found> scanPlayer(Player player, boolean remove) {
        List<Found> found = new ArrayList<>();
        String name = player.getName();
        Location at = player.getLocation();
        scanInventory(player.getInventory(), name + "'s inventory", at, name, remove, found);
        scanInventory(player.getEnderChest(), name + "'s ender chest", at, name, remove, found);
        ItemStack cursor = player.getItemOnCursor();
        ItemStack newCursor = scanItem(cursor, name + "'s cursor", at, name, remove, found);
        if (remove && newCursor != cursor) {
            player.setItemOnCursor(newCursor);
        }

        Inventory top = player.getOpenInventory().getTopInventory();
        if (top.getHolder() == player) {
            scanInventory(top, name + "'s crafting grid", at, name, remove, found);
        }

        return found;
    }

    private static void scanWorld(World world, boolean remove, List<Found> found) {
        BlockData eggData = Material.DRAGON_EGG.createBlockData();

        for (Chunk chunk : world.getLoadedChunks()) {
            for (BlockState state : chunk.getTileEntities()) {
                if (state instanceof Container container) {
                    scanInventory(container.getInventory(), "a " + pretty(state.getType()) + " at " + loc(state.getLocation()), state.getLocation(), null, remove, found);
                }
            }

            if (chunk.contains(eggData)) {
                int minY = world.getMinHeight();
                int maxY = world.getMaxHeight();

                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        for (int y = minY; y < maxY; y++) {
                            Block block = chunk.getBlock(x, y, z);
                            if (block.getType() == Material.DRAGON_EGG) {
                                found.add(new Found("placed egg block at " + loc(block.getLocation()), block.getLocation(), null));
                                if (remove) {
                                    block.setType(Material.AIR, false);
                                }
                            }
                        }
                    }
                }
            }
        }

        for (Entity entity : world.getEntities()) {
            if (!(entity instanceof Player)) {
                String where = pretty(entity.getType().name()) + " at " + loc(entity.getLocation());
                if (entity instanceof Item item) {
                    ItemStack stack = item.getItemStack();
                    ItemStack result = scanItem(stack, "dropped item at " + loc(entity.getLocation()), entity.getLocation(), null, remove, found);
                    if (remove && result != stack) {
                        if (result == null) {
                            item.remove();
                        } else {
                            item.setItemStack(result);
                        }
                    }
                } else if (entity instanceof ItemFrame frame) {
                    ItemStack stack = frame.getItem();
                    ItemStack result = scanItem(stack, where, entity.getLocation(), null, remove, found);
                    if (remove && result != stack) {
                        frame.setItem(result);
                    }
                } else {
                    if (entity instanceof InventoryHolder holder) {
                        scanInventory(holder.getInventory(), where, entity.getLocation(), null, remove, found);
                    }

                    if (entity instanceof LivingEntity living && living.getEquipment() != null) {
                        EntityEquipment eq = living.getEquipment();

                        for (EquipmentSlot slot : EquipmentSlot.values()) {
                            if (living.canUseEquipmentSlot(slot)) {
                                ItemStack stack = eq.getItem(slot);
                                ItemStack result = scanItem(stack, where + " (held/worn)", entity.getLocation(), null, remove, found);
                                if (remove && result != stack) {
                                    eq.setItem(slot, result);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static void scanInventory(Inventory inventory, String where, Location at, String holder, boolean remove, List<Found> found) {
        ItemStack[] contents = inventory.getContents();
        boolean changed = false;

        for (int i = 0; i < contents.length; i++) {
            ItemStack original = contents[i];
            ItemStack result = scanItem(original, where, at, holder, remove, found);
            if (result != original) {
                contents[i] = result;
                changed = true;
            }
        }

        if (remove && changed) {
            inventory.setContents(contents);
        }
    }

    private static ItemStack scanItem(ItemStack item, String where, Location at, String holder, boolean remove, List<Found> found) {
        if (item != null && !item.getType().isAir()) {
            if (item.getType() == Material.DRAGON_EGG) {
                found.add(new Found(item.getAmount() + "x dragon egg in " + where, at, holder));
                return remove ? null : item;
            }

            if (!item.hasItemMeta()) {
                return item;
            }

            ItemMeta meta = item.getItemMeta();
            if (meta instanceof BlockStateMeta bsm && bsm.hasBlockState() && bsm.getBlockState() instanceof Container container) {
                Inventory inner = container.getSnapshotInventory();
                int before = found.size();
                ItemStack[] contents = inner.getContents();
                boolean changed = false;

                for (int i = 0; i < contents.length; i++) {
                    ItemStack r = scanItem(contents[i], pretty(item.getType()) + " in " + where, at, holder, remove, found);
                    if (r != contents[i]) {
                        contents[i] = r;
                        changed = true;
                    }
                }

                if (remove && changed && found.size() > before) {
                    inner.setContents(contents);
                    bsm.setBlockState(container);
                    ItemStack copy = item.clone();
                    copy.setItemMeta(bsm);
                    return copy;
                }
            } else if (meta instanceof BundleMeta bundle && bundle.hasItems()) {
                List<ItemStack> kept = new ArrayList<>();
                boolean changed = false;

                for (ItemStack inner : bundle.getItems()) {
                    ItemStack r = scanItem(inner, "bundle in " + where, at, holder, remove, found);
                    if (r != inner) {
                        changed = true;
                    }

                    if (r != null) {
                        kept.add(r);
                    }
                }

                if (remove && changed) {
                    bundle.setItems(kept);
                    ItemStack copy = item.clone();
                    copy.setItemMeta(bundle);
                    return copy;
                }
            }

            return item;
        } else {
            return item;
        }
    }

    static String loc(Location l) {
        return l.getWorld().getName() + " " + l.getBlockX() + ", " + l.getBlockY() + ", " + l.getBlockZ();
    }

    private static String pretty(Material m) {
        return pretty(m.name());
    }

    private static String pretty(String s) {
        return s.toLowerCase().replace('_', ' ');
    }
}
