package emberforge.endReset;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public class EndReset extends JavaPlugin {
    private static final LegacyComponentSerializer SERIALIZER = LegacyComponentSerializer.builder()
        .character('&').hexCharacter('#').hexColors().build();

    private File dataFile;
    private boolean endLocked;
    private long lockUntil;          // 0 = until unlocked by hand
    private String lockReason = "";
    private final Set<UUID> allowed = new HashSet<>();
    private boolean huntActive;
    private final Set<UUID> checkedPlayers = new HashSet<>();
    private UUID reservedFor;
    private String lastHolder = "";
    private long lastHolderTime;
    private EndListener listener;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        // 1.0.x had a single top-level locked-message.
        if (getConfig().isSet("locked-message")) {
            if (!getConfig().isSet("messages.locked")) {
                getConfig().set("messages.locked", getConfig().getString("locked-message"));
            }
            getConfig().set("locked-message", null);
        }
        getConfig().options().copyDefaults(true);
        saveConfig();
        loadData();

        listener = new EndListener(this);
        getServer().getPluginManager().registerEvents(listener, this);
        EndResetCommand command = new EndResetCommand(this);
        getCommand("endreset").setExecutor(command);
        getCommand("endreset").setTabCompleter(command);

        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new EndExpansion(this).register();
            getLogger().info("PlaceholderAPI hooked!");
        }

        Bukkit.getScheduler().runTaskTimer(this, this::tickLock, 20L, 20L);
        getLogger().info("EndReset enabled. End locked: " + endLocked + ", egg hunt: " + huntActive);
    }

    public EndListener getListener() {
        return listener;
    }

    public World getEndWorld() {
        String name = getConfig().getString("end-world", "");
        if (name != null && !name.isEmpty()) {
            return Bukkit.getWorld(name);
        }
        for (World world : Bukkit.getWorlds()) {
            if (world.getEnvironment() == Environment.THE_END) {
                return world;
            }
        }
        return null;
    }

    // ---------- lock ----------

    public boolean isEndLocked() {
        return endLocked;
    }

    /** @param seconds 0 = until unlocked by hand */
    public void lock(long seconds, String reason) {
        endLocked = true;
        lockUntil = seconds > 0 ? System.currentTimeMillis() + seconds * 1000L : 0;
        lockReason = reason == null ? "" : reason;
        saveData();
        for (Player p : Bukkit.getOnlinePlayers()) {
            listener.kickOutIfLocked(p);
        }
    }

    public void unlock(boolean announce) {
        endLocked = false;
        lockUntil = 0;
        lockReason = "";
        saveData();
        if (announce && getConfig().getBoolean("lock.announce-unlock", true)) {
            Bukkit.broadcast(prefixed("unlocked-broadcast"));
            Title title = Title.title(msg("unlocked-title"), msg("unlocked-subtitle"),
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofSeconds(1)));
            String sound = getConfig().getString("lock.unlock-sound", "");
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.showTitle(title);
                if (sound != null && !sound.isBlank() && Key.parseable(sound)) {
                    p.playSound(Sound.sound(Key.key(sound), Sound.Source.MASTER, 1f, 1f));
                }
            }
        }
    }

    /** Seconds until a timed lock ends, or -1 if not timed. */
    public long lockSecondsLeft() {
        return endLocked && lockUntil > 0 ? Math.max(0, (lockUntil - System.currentTimeMillis() + 999) / 1000) : -1;
    }

    public String getLockReason() {
        return lockReason;
    }

    private void tickLock() {
        long left = lockSecondsLeft();
        if (left < 0) {
            return;
        }
        if (left == 0) {
            unlock(true);
            alert("&aThe timed lock ended, the End is open.");
            return;
        }
        if (getConfig().getLongList("lock.announce-before").contains(left)) {
            Bukkit.broadcast(prefixed("opens-in", "time", time(left)));
        }
    }

    public boolean isAllowed(UUID uuid) {
        return allowed.contains(uuid);
    }

    public boolean setAllowed(UUID uuid, boolean allow) {
        boolean changed = allow ? allowed.add(uuid) : allowed.remove(uuid);
        saveData();
        return changed;
    }

    public Set<UUID> getAllowed() {
        return Collections.unmodifiableSet(allowed);
    }

    /** True if this player may go into the End right now. */
    public boolean mayEnter(Player p) {
        return !endLocked || p.hasPermission("endreset.bypass") || allowed.contains(p.getUniqueId());
    }

    /** The "locked" message for a player, with time and reason filled in. */
    public Component lockedMessage() {
        long left = lockSecondsLeft();
        String time = left > 0 ? raw("locked-time", "time", time(left)) : "";
        return msg("locked", "time", time, "reason", lockReason);
    }

    // ---------- egg hunt ----------

    public boolean isHuntActive() {
        return huntActive;
    }

    public void startHunt() {
        huntActive = true;
        checkedPlayers.clear();
        saveData();
    }

    public void stopHunt() {
        huntActive = false;
        checkedPlayers.clear();
        saveData();
    }

    public boolean wasChecked(UUID uuid) {
        return checkedPlayers.contains(uuid);
    }

    public void markChecked(UUID uuid) {
        checkedPlayers.add(uuid);
        saveData();
    }

    public int getCheckedCount() {
        return checkedPlayers.size();
    }

    // ---------- reservation / holder ----------

    public UUID getReservedFor() {
        return reservedFor;
    }

    public String reservedName() {
        if (reservedFor == null) {
            return "";
        }
        String name = Bukkit.getOfflinePlayer(reservedFor).getName();
        return name == null ? reservedFor.toString() : name;
    }

    public void setReservedFor(UUID uuid) {
        reservedFor = uuid;
        saveData();
    }

    public String getLastHolder() {
        return lastHolder;
    }

    public long getLastHolderTime() {
        return lastHolderTime;
    }

    public void setLastHolder(String name) {
        lastHolder = name;
        lastHolderTime = System.currentTimeMillis();
        saveData();
    }

    // ---------- data ----------

    private void loadData() {
        dataFile = new File(getDataFolder(), "data.yml");
        YamlConfiguration data = YamlConfiguration.loadConfiguration(dataFile);
        endLocked = data.getBoolean("end-locked", false);
        lockUntil = data.getLong("lock.until", 0);
        lockReason = data.getString("lock.reason", "");
        readUuids(data.getStringList("lock.allowed"), allowed);
        huntActive = data.getBoolean("hunt.active", false);
        readUuids(data.getStringList("hunt.checked"), checkedPlayers);
        String reserved = data.getString("egg.reserved-for", "");
        try {
            reservedFor = reserved.isEmpty() ? null : UUID.fromString(reserved);
        } catch (IllegalArgumentException e) {
            reservedFor = null;
        }
        lastHolder = data.getString("egg.last-holder", "");
        lastHolderTime = data.getLong("egg.last-holder-time", 0);
    }

    private static void readUuids(List<String> from, Set<UUID> into) {
        for (String s : from) {
            try {
                into.add(UUID.fromString(s));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private void saveData() {
        YamlConfiguration data = new YamlConfiguration();
        data.set("end-locked", endLocked);
        data.set("lock.until", lockUntil);
        data.set("lock.reason", lockReason);
        data.set("lock.allowed", allowed.stream().map(UUID::toString).toList());
        data.set("hunt.active", huntActive);
        data.set("hunt.checked", checkedPlayers.stream().map(UUID::toString).toList());
        data.set("egg.reserved-for", reservedFor == null ? "" : reservedFor.toString());
        data.set("egg.last-holder", lastHolder);
        data.set("egg.last-holder-time", lastHolderTime);
        try {
            data.save(dataFile);
        } catch (IOException e) {
            getLogger().warning("Could not save data.yml: " + e.getMessage());
        }
    }

    // ---------- messages / logging ----------

    public static Component color(String message) {
        return SERIALIZER.deserialize(message == null ? "" : message);
    }

    public String raw(String key, Object... replacements) {
        String text = getConfig().getString("messages." + key, "");
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            text = text.replace("%" + replacements[i] + "%", String.valueOf(replacements[i + 1]));
        }
        return text;
    }

    public Component msg(String key, Object... replacements) {
        return color(raw(key, replacements));
    }

    public Component prefixed(String key, Object... replacements) {
        return color(raw("prefix") + raw(key, replacements));
    }

    /** Sends to everyone with endreset.notify, the console, and egg-log.txt. */
    public void alert(String message) {
        Component c = color(raw("prefix") + message);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("endreset.notify")) {
                p.sendMessage(c);
            }
        }
        Bukkit.getConsoleSender().sendMessage(c);
        log(message);
    }

    public void log(String message) {
        getDataFolder().mkdirs();
        String time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        try (PrintWriter out = new PrintWriter(new FileWriter(new File(getDataFolder(), "egg-log.txt"), StandardCharsets.UTF_8, true))) {
            out.println("[" + time + "] " + message.replaceAll("&(#[0-9a-fA-F]{6}|[0-9a-fk-or])", ""));
        } catch (IOException e) {
            getLogger().warning("Could not write egg-log.txt: " + e.getMessage());
        }
    }

    public List<String> history(int lines) {
        File file = new File(getDataFolder(), "egg-log.txt");
        if (!file.exists()) {
            return List.of();
        }
        try {
            List<String> all = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
            return new ArrayList<>(all.subList(Math.max(0, all.size() - lines), all.size()));
        } catch (IOException e) {
            return List.of("Could not read egg-log.txt: " + e.getMessage());
        }
    }

    public static void send(CommandSender to, String text) {
        to.sendMessage(color(text));
    }

    /** 3725 -> "1h 2m", 75 -> "1m 15s" */
    public static String time(long seconds) {
        if (seconds < 60) {
            return seconds + "s";
        }
        if (seconds < 3600) {
            long s = seconds % 60;
            return seconds / 60 + "m" + (s > 0 ? " " + s + "s" : "");
        }
        long m = seconds % 3600 / 60;
        return seconds / 3600 + "h" + (m > 0 ? " " + m + "m" : "");
    }

    /** "90", "90s", "30m", "2h", "1d" -> seconds, or -1 */
    public static long parseTime(String text) {
        try {
            String t = text.toLowerCase().trim();
            long mult = 1;
            char last = t.charAt(t.length() - 1);
            if (Character.isLetter(last)) {
                mult = switch (last) {
                    case 's' -> 1;
                    case 'm' -> 60;
                    case 'h' -> 3600;
                    case 'd' -> 86400;
                    default -> -1;
                };
                t = t.substring(0, t.length() - 1);
            }
            long v = Long.parseLong(t) * mult;
            return mult > 0 && v > 0 ? v : -1;
        } catch (RuntimeException e) {
            return -1;
        }
    }
}
