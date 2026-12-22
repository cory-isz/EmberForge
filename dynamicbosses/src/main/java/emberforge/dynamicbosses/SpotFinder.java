package emberforge.dynamicbosses;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Difficulty;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Looks for a place in the boss's biome, away from players.
 * Biomes are checked from the world seed first, so chunks are only loaded (async) where they already fit.
 */
final class SpotFinder {

    private static final int PROBES_PER_TICK = 40;

    private final DynamicBosses plugin;
    private final BossDef def;
    private final Consumer<Location> done; // null when nothing was found
    private int probes, chunks;

    SpotFinder(DynamicBosses plugin, BossDef def, Consumer<Location> done) {
        this.plugin = plugin;
        this.def = def;
        this.done = done;
    }

    static boolean allowed(World w, Settings s) {
        if (w.getDifficulty() == Difficulty.PEACEFUL) return false;
        return s.worlds().isEmpty() ? w.getEnvironment() == World.Environment.NORMAL
            : w.getEnvironment() != World.Environment.NETHER && s.worlds().contains(w.getName());
    }

    static List<Player> anchors(Settings s) {
        List<Player> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (allowed(p.getWorld(), s)) out.add(p);
        return out;
    }

    void search() {
        try {
            probe();
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    /** Always reports back, or no boss could ever spawn again. */
    private void fail(Throwable e) {
        plugin.getLogger().log(Level.WARNING, "Looking for a boss spot failed", e);
        done.accept(null);
    }

    private void probe() {
        Settings s = plugin.settings();
        List<Player> anchors = anchors(s);
        if (anchors.isEmpty()) {
            done.accept(null);
            return;
        }
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < PROBES_PER_TICK; i++) {
            if (chunks >= s.maxAttempts() || probes >= s.biomeProbes()) {
                done.accept(null);
                return;
            }
            probes++;
            Player anchor = anchors.get(r.nextInt(anchors.size()));
            World w = anchor.getWorld();
            double angle = r.nextDouble(Math.PI * 2), distance = r.nextDouble(s.minDistance(), s.maxDistance() + 1.0);
            int x = (int) Math.floor(anchor.getX() + Math.cos(angle) * distance);
            int z = (int) Math.floor(anchor.getZ() + Math.sin(angle) * distance);
            if (!insideBorder(w, x, z)) continue;
            int guess = w.getSeaLevel() + 20;
            if (!def.biomes().contains(w.getComputedBiome(x, guess, z).getKey())) continue;
            chunks++;
            w.getChunkAtAsync(x >> 4, z >> 4, true).whenComplete((chunk, error) -> plugin.runNextTick(() -> {
                if (error != null) plugin.getLogger().log(Level.WARNING, "A chunk failed to load while looking for a boss spot", error);
                Location spot;
                try {
                    spot = chunk == null ? null : check(chunk, x, z);
                } catch (RuntimeException e) {
                    fail(e);
                    return;
                }
                if (spot != null) done.accept(spot);
                else search();
            }));
            return;
        }
        plugin.runNextTick(this::search);
    }

    private static boolean insideBorder(World w, int x, int z) {
        for (int dx = -16; dx <= 16; dx += 32) {
            for (int dz = -16; dz <= 16; dz += 32) {
                if (!w.getWorldBorder().isInside(new Location(w, x + dx, 0, z + dz))) return false;
            }
        }
        return true;
    }

    /** Tries a few columns of a loaded chunk, staying off its edge so no neighbour gets loaded. */
    private Location check(Chunk chunk, int x, int z) {
        World w = chunk.getWorld();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < 12; i++) {
            int bx = i == 0 ? Math.clamp(x & 15, 2, 13) : r.nextInt(2, 14);
            int bz = i == 0 ? Math.clamp(z & 15, 2, 13) : r.nextInt(2, 14);
            Location at = ground(w, (chunk.getX() << 4) + bx, (chunk.getZ() << 4) + bz);
            if (at == null || !def.biomes().contains(w.getBiome(at).getKey())) continue;
            if (plugin.protection().isNearProtected(at)) continue;
            // Also far enough from everyone else
            double min = plugin.settings().minDistance();
            if (w.getPlayers().stream().anyMatch(p -> Math.hypot(p.getX() - at.getX(), p.getZ() - at.getZ()) < min)) continue;
            return at;
        }
        return null;
    }

    /** Flat, solid, dry ground with room for something big. */
    static Location ground(World w, int x, int z) {
        int y = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        if (y <= w.getMinHeight() || y + 6 >= w.getMaxHeight()) return null;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int top = w.getHighestBlockYAt(x + dx, z + dz, HeightMap.MOTION_BLOCKING_NO_LEAVES);
                if (Math.abs(top - y) > 1) return null;
                Block floor = w.getBlockAt(x + dx, top, z + dz);
                Material m = floor.getType();
                if (!m.isSolid() || floor.isLiquid() || m == Material.MAGMA_BLOCK || m == Material.CACTUS || m == Material.CAMPFIRE
                    || m == Material.SOUL_CAMPFIRE || m == Material.POWDER_SNOW) return null;
                for (int up = 2; up <= 5; up++) if (!w.getBlockAt(x + dx, y + up, z + dz).isPassable()) return null;
            }
        }
        return new Location(w, x + 0.5, y + 1, z + 0.5);
    }
}
