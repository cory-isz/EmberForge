package emberforge.antiLag.manager;

import emberforge.antiLag.AntiLag;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;

public class CleanupManager {
    public static int removed = 0;

    public static void cleanup() {
        removed = 0;
        FileConfiguration config = AntiLag.getInstance().getConfig();
        boolean items = config.getBoolean("settings.remove-items", true);
        boolean arrows = config.getBoolean("settings.remove-arrows", true);
        boolean xp = config.getBoolean("settings.remove-xp", true);

        for (World world : AntiLag.getInstance().getServer().getWorlds()) {
            for (Entity entity : world.getEntities()) {
                boolean remove = items && entity instanceof Item
                    || arrows && entity instanceof AbstractArrow && entity.getType() != EntityType.TRIDENT
                    || xp && entity instanceof ExperienceOrb;
                if (remove) {
                    entity.remove();
                    removed++;
                }
            }
        }
    }
}
