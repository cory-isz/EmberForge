package admingui.panel.rtp;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;

/** Decides whether a column has a safe place to stand. The column's chunk must be loaded. Main thread only. */
final class SafeSpots {
   private static final Set<Material> UNSAFE_FLOOR = EnumSet.of(
      Material.MAGMA_BLOCK, Material.CACTUS, Material.CAMPFIRE, Material.SOUL_CAMPFIRE, Material.POWDER_SNOW,
      Material.POINTED_DRIPSTONE, Material.SWEET_BERRY_BUSH, Material.BEDROCK, Material.WITHER_ROSE, Material.FIRE,
      Material.SOUL_FIRE, Material.LAVA, Material.WATER, Material.SCAFFOLDING, Material.COBWEB, Material.HONEY_BLOCK
   );

   private SafeSpots() {
   }

   /** Where a player could stand in this column, or null. Checks biome rules too. */
   static Location find(World world, int x, int z, RtpDestination destination, Set<String> blockedBiomes) {
      Location spot = world.getEnvironment() == World.Environment.NETHER ? nether(world, x, z) : surface(world, x, z, destination.minY());
      if (spot == null) {
         return null;
      }
      // Through Keyed: Biome is an enum on 1.21.1 and an interface from 1.21.3, and this call works on both.
      org.bukkit.Keyed biomeKey = world.getBlockAt(spot).getBiome();
      String biome = biomeKey.getKey().getKey().toLowerCase(Locale.ROOT);
      if (blockedBiomes.contains(biome) && !destination.biomes().contains(biome)) {
         return null;
      }
      if (!destination.biomes().isEmpty() && !destination.biomes().contains(biome)) {
         return null;
      }
      return spot;
   }

   private static Location surface(World world, int x, int z, int minY) {
      int y = world.getHighestBlockYAt(x, z);
      if (y < Math.max(minY, world.getMinHeight() + 1) || y > world.getMaxHeight() - 3) {
         return null;
      }
      Block floor = world.getBlockAt(x, y, z);
      String name = floor.getType().name();
      if (!safeFloor(floor.getType()) || name.contains("LEAVES") || name.endsWith("_LOG") || name.endsWith("_WOOD")) {
         return null;
      }
      if (!passable(world.getBlockAt(x, y + 1, z)) || !passable(world.getBlockAt(x, y + 2, z))) {
         return null;
      }
      return new Location(world, x + 0.5, y + 1, z + 0.5);
   }

   /** Scans down from below the roof for a solid floor with two blocks of air above. */
   private static Location nether(World world, int x, int z) {
      int top = Math.min(world.getMaxHeight(), 127) - 3;
      int bottom = Math.max(world.getMinHeight() + 1, 31);
      for (int y = top; y >= bottom; y--) {
         if (safeFloor(world.getBlockAt(x, y - 1, z).getType())
            && passable(world.getBlockAt(x, y, z))
            && passable(world.getBlockAt(x, y + 1, z))
            && !hazardNear(world, x, y - 1, z)) {
            return new Location(world, x + 0.5, y, z + 0.5);
         }
      }
      return null;
   }

   /** Lava right next to the floor in the nether is a death trap. */
   private static boolean hazardNear(World world, int x, int y, int z) {
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            Material type = world.getBlockAt(x + dx, y + 1, z + dz).getType();
            if (type == Material.LAVA || type == Material.FIRE || type == Material.SOUL_FIRE) {
               return true;
            }
         }
      }
      return false;
   }

   static boolean safeFloor(Material material) {
      return material.isSolid() && !UNSAFE_FLOOR.contains(material);
   }

   private static boolean passable(Block block) {
      Material type = block.getType();
      return type.isAir() || !type.isSolid() && type != Material.LAVA && type != Material.WATER && type != Material.FIRE
         && type != Material.SOUL_FIRE && type != Material.POWDER_SNOW && type != Material.COBWEB && type != Material.SWEET_BERRY_BUSH;
   }

   static boolean insideBorder(World world, double x, double z, double margin) {
      WorldBorder border = world.getWorldBorder();
      Location center = border.getCenter();
      double half = border.getSize() / 2.0 - margin;
      return half > 0.0 && Math.abs(x - center.getX()) <= half && Math.abs(z - center.getZ()) <= half;
   }
}
