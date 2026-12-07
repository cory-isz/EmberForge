package emberforge.antiLag.manager;

import emberforge.antiLag.AntiLag;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;

public class CleanupManager {
    /** Entities removed by the last cleanup (kept for older placeholders/plugins). */
    public static int removed = 0;
    /** Entities removed since the server started. */
    public static long totalRemoved = 0;
    /** System time of the last cleanup, 0 if none yet. */
    public static long lastCleanup = 0;

    public record Result(int total, Map<String, Integer> perWorld, List<ItemStack> items) {
    }

    /** Cleans every enabled world. */
    public static Result cleanup() {
        return run(null, false);
    }

    /** Counts what a cleanup would remove without removing anything. */
    public static int count() {
        return run(null, true).total();
    }

    /**
     * @param only   a single world to clean, or null for all enabled worlds
     * @param dryRun true = only count
     */
    public static Result run(World only, boolean dryRun) {
        FileConfiguration c = AntiLag.getInstance().getConfig();
        boolean items = c.getBoolean("remove.items", c.getBoolean("settings.remove-items", true));
        boolean arrows = c.getBoolean("remove.arrows", c.getBoolean("settings.remove-arrows", true));
        boolean xp = c.getBoolean("remove.xp", c.getBoolean("settings.remove-xp", true));
        Set<EntityType> extra = EnumSet.noneOf(EntityType.class);
        for (String name : c.getStringList("remove.extra-entities")) {
            try {
                EntityType type = EntityType.valueOf(name.trim().toUpperCase(Locale.ROOT));
                if (type != EntityType.PLAYER) {
                    extra.add(type);
                }
            } catch (IllegalArgumentException e) {
                AntiLag.getInstance().getLogger().warning("Unknown entity type in remove.extra-entities: " + name);
            }
        }
        Set<Material> protectedMaterials = EnumSet.noneOf(Material.class);
        for (String name : c.getStringList("protect.materials")) {
            Material m = Material.matchMaterial(name.trim());
            if (m != null) {
                protectedMaterials.add(m);
            }
        }
        boolean protectNamed = c.getBoolean("protect.named-items", true);
        int minAgeTicks = Math.max(0, c.getInt("protect.min-age-seconds", 0)) * 20;
        double radius = c.getDouble("protect.near-player-radius", 0);
        List<String> disabled = c.getStringList("settings.disabled-worlds");

        int total = 0;
        Map<String, Integer> perWorld = new LinkedHashMap<>();
        List<ItemStack> removedItems = new ArrayList<>();

        for (World world : Bukkit.getWorlds()) {
            if (only != null ? !world.equals(only) : disabled.contains(world.getName())) {
                continue;
            }
            int count = 0;
            for (Entity entity : world.getEntities()) {
                boolean remove;
                if (entity instanceof Item item) {
                    remove = items && !isProtected(item, protectedMaterials, protectNamed, minAgeTicks, radius);
                } else if (entity instanceof AbstractArrow) {
                    remove = arrows && entity.getType() != EntityType.TRIDENT || extra.contains(entity.getType());
                } else if (entity instanceof ExperienceOrb) {
                    remove = xp;
                } else {
                    remove = extra.contains(entity.getType());
                }
                if (!remove || entity.isDead()) {
                    continue;
                }
                count++;
                if (!dryRun) {
                    if (entity instanceof Item item) {
                        removedItems.add(item.getItemStack().clone());
                    }
                    entity.remove();
                }
            }
            if (count > 0) {
                perWorld.put(world.getName(), count);
            }
            total += count;
        }

        if (!dryRun) {
            removed = total;
            totalRemoved += total;
            lastCleanup = System.currentTimeMillis();
        }
        return new Result(total, perWorld, removedItems);
    }

    private static boolean isProtected(Item item, Set<Material> materials, boolean named, int minAgeTicks, double radius) {
        ItemStack stack = item.getItemStack();
        if (materials.contains(stack.getType())) {
            return true;
        }
        if (named && stack.hasItemMeta() && stack.getItemMeta().hasDisplayName()) {
            return true;
        }
        if (minAgeTicks > 0 && item.getTicksLived() < minAgeTicks) {
            return true;
        }
        return radius > 0 && !item.getLocation().getNearbyPlayers(radius).isEmpty();
    }

    /** Ground items right now, in enabled worlds. */
    public static int groundItems() {
        List<String> disabled = AntiLag.getInstance().getConfig().getStringList("settings.disabled-worlds");
        int n = 0;
        for (World world : Bukkit.getWorlds()) {
            if (!disabled.contains(world.getName())) {
                n += world.getEntitiesByClass(Item.class).size();
            }
        }
        return n;
    }
}
