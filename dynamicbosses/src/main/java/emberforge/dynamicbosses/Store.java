package emberforge.dynamicbosses;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * data.yml: the living boss, the timer, unclaimed loot and the log, always written together.
 * One file means a boss can't be both dead and alive after a crash.
 */
final class Store {

    static final int LOG_SIZE = 20;

    /** Loot waiting for a player: an item (Base64) or a console command. */
    record Claim(String item, String command) {
    }

    private final Path file;
    private final Logger log;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> new Thread(r, "DynamicBosses-save"));

    long nextSpawn;
    ConfigurationSection savedBoss; // only while loading
    final Map<UUID, List<Claim>> claims = new HashMap<>();
    final Deque<String> history = new ArrayDeque<>();

    Store(Path file, Logger log) {
        this.file = file;
        this.log = log;
    }

    void load() {
        if (!Files.exists(file)) return;
        YamlConfiguration yml = new YamlConfiguration();
        try {
            yml.loadFromString(Files.readString(file));
        } catch (IOException | InvalidConfigurationException e) {
            Path copy = file.resolveSibling("data-broken-" + System.currentTimeMillis() + ".yml");
            try {
                Files.copy(file, copy);
            } catch (IOException again) {
                log.log(Level.WARNING, "Could not keep a copy of data.yml", again);
            }
            log.log(Level.SEVERE, "data.yml can't be read. A copy was kept as " + copy.getFileName() + " and a fresh one is started.", e);
            return;
        }
        nextSpawn = yml.getLong("next-spawn");
        savedBoss = yml.getConfigurationSection("boss");
        history.addAll(yml.getStringList("log"));
        ConfigurationSection c = yml.getConfigurationSection("claims");
        if (c == null) return;
        for (String id : c.getKeys(false)) {
            List<Claim> list = new ArrayList<>();
            for (Map<?, ?> m : c.getMapList(id)) {
                if (m.get("item") instanceof String s) list.add(new Claim(s, null));
                else if (m.get("command") instanceof String s) list.add(new Claim(null, s));
            }
            try {
                if (!list.isEmpty()) claims.put(UUID.fromString(id), list);
            } catch (IllegalArgumentException e) {
                log.warning("data.yml: claims for '" + id + "' are ignored, that is not a player id.");
            }
        }
    }

    void addLog(String line) {
        history.addLast(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) + "  " + line);
        while (history.size() > LOG_SIZE) history.removeFirst();
    }

    /** @param now wait until it is on disk */
    void save(Boss boss, boolean now) {
        YamlConfiguration yml = new YamlConfiguration();
        yml.set("next-spawn", nextSpawn);
        if (boss != null) boss.save(yml.createSection("boss"));
        claims.forEach((id, list) -> yml.set("claims." + id,
            list.stream().map(c -> c.item() != null ? Map.of("item", c.item()) : Map.of("command", c.command())).toList()));
        yml.set("log", new ArrayList<>(history));
        String text = yml.saveToString();
        var task = writer.submit(() -> write(text));
        if (!now) return;
        try {
            task.get(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.log(Level.SEVERE, "Saving data.yml took too long or failed", e);
        }
    }

    private void write(String text) {
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(tmp, text);
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            log.log(Level.SEVERE, "Could not write data.yml", e);
        }
    }

    void close() {
        writer.shutdown();
    }
}
