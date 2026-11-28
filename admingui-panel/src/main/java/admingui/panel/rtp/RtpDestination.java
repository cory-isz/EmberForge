package admingui.panel.rtp;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;

/** One place /rtp can send you: a world plus a distance range and rules. */
public record RtpDestination(
   String id,
   String world,
   String center,
   int minRadius,
   int maxRadius,
   int slot,
   String icon,
   String name,
   List<String> lore,
   String permission,
   double cost,
   long cooldown,
   Set<String> biomes,
   int minY
) {
   static RtpDestination parse(String id, ConfigurationSection section) {
      int min = Math.max(0, section.getInt("min-radius", 0));
      int max = Math.max(min + 16, section.getInt("max-radius", 5000));
      Set<String> biomes = new HashSet<>();
      for (String biome : section.getStringList("biomes")) {
         biomes.add(biome.toLowerCase(Locale.ROOT).replace("minecraft:", ""));
      }
      return new RtpDestination(
         id,
         section.getString("world", "world"),
         section.getString("center", "border"),
         min,
         max,
         section.getInt("slot", -1),
         section.getString("icon", "GRASS_BLOCK"),
         section.getString("name", "<green>" + id),
         section.getStringList("lore"),
         section.getString("permission", ""),
         section.getDouble("cost", -1.0),
         section.getLong("cooldown", -1L),
         Set.copyOf(biomes),
         section.getInt("min-y", 40)
      );
   }

   public World bukkitWorld() {
      return Bukkit.getWorld(this.world);
   }

   /** Center of the search ring: the border center, the world spawn, or fixed "x,z" coordinates. */
   public double[] centerOf(World world) {
      if (this.center.equalsIgnoreCase("spawn")) {
         Location spawn = world.getSpawnLocation();
         return new double[]{spawn.getX(), spawn.getZ()};
      }
      if (this.center.contains(",")) {
         String[] parts = this.center.split(",");
         try {
            return new double[]{Double.parseDouble(parts[0].trim()), Double.parseDouble(parts[1].trim())};
         } catch (NumberFormatException e) {
            // fall through to the border center
         }
      }
      Location border = world.getWorldBorder().getCenter();
      return new double[]{border.getX(), border.getZ()};
   }
}
