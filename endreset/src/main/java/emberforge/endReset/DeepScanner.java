package emberforge.endReset;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.entity.Player;

/**
 * Looks for dragon eggs in places the server can't see live: saved data of offline players,
 * and chunks on disk that aren't loaded. Only reads files, never changes them.
 */
public final class DeepScanner {
    private static final byte[] EGG = "minecraft:dragon_egg".getBytes(StandardCharsets.UTF_8);
    private static final Pattern UUID_FILE = Pattern.compile("([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})\\.dat");
    private static final Pattern REGION_FILE = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");
    private static volatile boolean running;

    /** A hit on disk. player != null for player data, otherwise world + chunk. */
    public record Hit(UUID player, World world, int chunkX, int chunkZ, boolean entities) {
    }

    public record Result(List<Hit> hits, int playerFiles, int regionFiles, int skippedChunks, long millis) {
    }

    private record RegionDir(Path dir, World world, boolean entities) {
    }

    private DeepScanner() {
    }

    public static boolean isRunning() {
        return running;
    }

    /** Collects the files on the main thread, scans them async, and calls back on the main thread. */
    public static boolean start(EndReset plugin, Consumer<Result> done) {
        if (running) {
            return false;
        }
        running = true;
        if (plugin.getConfig().getBoolean("deep-scan.save-first", true)) {
            for (World w : Bukkit.getWorlds()) {
                w.save();
            }
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.saveData();
            }
        }
        Set<UUID> online = new HashSet<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            online.add(p.getUniqueId()); // scanned live by /endreset find instead
        }
        List<World> worlds = new ArrayList<>(Bukkit.getWorlds());
        Path mainFolder = worlds.get(0).getWorldFolder().toPath();

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            long start = System.currentTimeMillis();
            List<Hit> hits = new ArrayList<>();
            int[] counts = new int[3];
            try {
                scanPlayers(mainFolder, online, hits, counts);
                for (RegionDir dir : regionDirs(worlds)) {
                    scanRegions(dir, hits, counts);
                }
            } catch (Exception e) {
                plugin.getLogger().warning("Deep scan problem: " + e);
            }
            Result result = new Result(hits, counts[0], counts[1], counts[2], System.currentTimeMillis() - start);
            Bukkit.getScheduler().runTask(plugin, () -> {
                running = false;
                done.accept(result);
            });
        });
        return true;
    }

    // ---------- players ----------

    private static void scanPlayers(Path mainFolder, Set<UUID> online, List<Hit> hits, int[] counts) throws IOException {
        // Player files are UUID.dat in "playerdata" (or "players/data" on newer versions).
        try (Stream<Path> walk = Files.walk(mainFolder, 3)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                Matcher m = UUID_FILE.matcher(file.getFileName().toString());
                if (!m.matches() || file.toString().contains(File.separator + "region" + File.separator)) {
                    continue;
                }
                UUID uuid = UUID.fromString(m.group(1));
                if (online.contains(uuid)) {
                    continue;
                }
                counts[0]++;
                try (InputStream in = new GZIPInputStream(Files.newInputStream(file))) {
                    if (contains(in.readAllBytes(), EGG)) {
                        hits.add(new Hit(uuid, null, 0, 0, false));
                    }
                } catch (IOException ignored) {
                    // not a player file / damaged
                }
            }
        }
    }

    // ---------- chunks ----------

    private static List<RegionDir> regionDirs(List<World> worlds) throws IOException {
        Map<Path, RegionDir> dirs = new LinkedHashMap<>();
        for (World world : worlds) {
            try (Stream<Path> walk = Files.walk(world.getWorldFolder().toPath(), 6)) {
                for (Path dir : walk.filter(Files::isDirectory).toList()) {
                    String name = dir.getFileName().toString();
                    if (!name.equals("region") && !name.equals("entities")) {
                        continue;
                    }
                    Path real = dir.toRealPath();
                    if (!dirs.containsKey(real)) {
                        dirs.put(real, new RegionDir(real, owner(real, worlds), name.equals("entities")));
                    }
                }
            }
        }
        return new ArrayList<>(dirs.values());
    }

    /** Which world a region folder belongs to: the world folder it is in, using the dimension name as a hint. */
    private static World owner(Path dir, List<World> worlds) {
        String path = dir.toString().replace('\\', '/');
        Environment hint = path.contains("/DIM1/") || path.contains("the_end") ? Environment.THE_END
            : path.contains("/DIM-1/") || path.contains("the_nether") ? Environment.NETHER : null;
        World best = null;
        int bestLen = -1;
        for (World w : worlds) {
            Path folder;
            try {
                folder = w.getWorldFolder().toPath().toRealPath();
            } catch (IOException e) {
                continue;
            }
            boolean envOk = hint == null || w.getEnvironment() == hint;
            if (dir.startsWith(folder) && envOk && folder.toString().length() > bestLen) {
                best = w;
                bestLen = folder.toString().length();
            }
        }
        if (best == null && hint != null) {
            for (World w : worlds) {
                if (w.getEnvironment() == hint) {
                    return w;
                }
            }
        }
        return best != null ? best : worlds.get(0);
    }

    private static void scanRegions(RegionDir dir, List<Hit> hits, int[] counts) throws IOException {
        try (Stream<Path> list = Files.list(dir.dir())) {
            for (Path file : list.toList()) {
                Matcher m = REGION_FILE.matcher(file.getFileName().toString());
                if (!m.matches()) {
                    continue;
                }
                counts[1]++;
                int rx = Integer.parseInt(m.group(1));
                int rz = Integer.parseInt(m.group(2));
                try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r")) {
                    if (raf.length() < 8192) {
                        continue;
                    }
                    byte[] header = new byte[4096];
                    raf.readFully(header);
                    for (int i = 0; i < 1024; i++) {
                        int offset = ((header[i * 4] & 0xFF) << 16) | ((header[i * 4 + 1] & 0xFF) << 8) | (header[i * 4 + 2] & 0xFF);
                        if (offset < 2) {
                            continue;
                        }
                        int cx = rx * 32 + (i & 31);
                        int cz = rz * 32 + (i >> 5);
                        byte[] data = readChunk(raf, offset, dir.dir(), cx, cz);
                        if (data == null) {
                            counts[2]++;
                        } else if (contains(data, EGG)) {
                            hits.add(new Hit(null, dir.world(), cx, cz, dir.entities()));
                        }
                    }
                } catch (IOException ignored) {
                    // damaged or being written; skip
                }
            }
        }
    }

    /** Decompressed chunk data, or null if it can't be read (unknown compression). */
    private static byte[] readChunk(RandomAccessFile raf, int sector, Path dir, int cx, int cz) throws IOException {
        long pos = (long) sector * 4096;
        if (pos + 5 > raf.length()) {
            return null;
        }
        raf.seek(pos);
        int length = raf.readInt();
        int type = raf.readUnsignedByte();
        byte[] raw;
        if ((type & 0x80) != 0) {
            Path external = dir.resolve("c." + cx + "." + cz + ".mcc");
            if (!Files.exists(external)) {
                return null;
            }
            raw = Files.readAllBytes(external);
            type &= 0x7F;
        } else {
            if (length <= 1 || pos + 4 + length > raf.length()) {
                return null;
            }
            raw = new byte[length - 1];
            raf.readFully(raw);
        }
        InputStream in = switch (type) {
            case 1 -> new GZIPInputStream(new ByteArrayInputStream(raw));
            case 2 -> new InflaterInputStream(new ByteArrayInputStream(raw));
            case 3 -> new ByteArrayInputStream(raw);
            default -> null; // e.g. LZ4 (type 4) isn't supported here
        };
        if (in == null) {
            return null;
        }
        try (in; ByteArrayOutputStream out = new ByteArrayOutputStream(raw.length * 4)) {
            in.transferTo(out);
            return out.toByteArray();
        }
    }

    private static boolean contains(byte[] data, byte[] pattern) {
        outer:
        for (int i = 0; i <= data.length - pattern.length; i++) {
            if (data[i] != pattern[0]) {
                continue;
            }
            for (int j = 1; j < pattern.length; j++) {
                if (data[i + j] != pattern[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }
}
