package emberforge.endReset;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public class EndReset extends JavaPlugin {
    private File dataFile;
    private boolean endLocked;
    private boolean huntActive;
    private final Set<UUID> checkedPlayers = new HashSet<>();

    public void onEnable() {
        this.saveDefaultConfig();
        this.loadData();
        EndResetCommand command = new EndResetCommand(this);
        this.getCommand("endreset").setExecutor(command);
        this.getCommand("endreset").setTabCompleter(command);
        this.getServer().getPluginManager().registerEvents(new EndListener(this), this);
        this.getLogger().info("EndReset enabled. End locked: " + this.endLocked + ", egg hunt: " + this.huntActive);
    }

    public World getEndWorld() {
        String name = this.getConfig().getString("end-world", "");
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

    public boolean isEndLocked() {
        return this.endLocked;
    }

    public void setEndLocked(boolean locked) {
        this.endLocked = locked;
        this.saveData();
    }

    public boolean isHuntActive() {
        return this.huntActive;
    }

    public void startHunt() {
        this.huntActive = true;
        this.checkedPlayers.clear();
        this.saveData();
    }

    public void stopHunt() {
        this.huntActive = false;
        this.checkedPlayers.clear();
        this.saveData();
    }

    public boolean wasChecked(UUID uuid) {
        return this.checkedPlayers.contains(uuid);
    }

    public void markChecked(UUID uuid) {
        this.checkedPlayers.add(uuid);
        this.saveData();
    }

    public int getCheckedCount() {
        return this.checkedPlayers.size();
    }

    private void loadData() {
        this.dataFile = new File(this.getDataFolder(), "data.yml");
        YamlConfiguration data = YamlConfiguration.loadConfiguration(this.dataFile);
        this.endLocked = data.getBoolean("end-locked", false);
        this.huntActive = data.getBoolean("hunt.active", false);

        for (String s : data.getStringList("hunt.checked")) {
            try {
                this.checkedPlayers.add(UUID.fromString(s));
            } catch (IllegalArgumentException var5) {
            }
        }
    }

    private void saveData() {
        YamlConfiguration data = new YamlConfiguration();
        data.set("end-locked", this.endLocked);
        data.set("hunt.active", this.huntActive);
        data.set("hunt.checked", this.checkedPlayers.stream().map(UUID::toString).toList());

        try {
            data.save(this.dataFile);
        } catch (IOException e) {
            this.getLogger().warning("Could not save data.yml: " + e.getMessage());
        }
    }

    public static Component color(String message) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(message);
    }

    public void alert(String message) {
        Component c = color("&6[EndReset] &f" + message);

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("endreset.notify")) {
                p.sendMessage(c);
            }
        }

        ConsoleCommandSender console = Bukkit.getConsoleSender();
        console.sendMessage(c);
        this.log(message);
    }

    public void log(String message) {
        this.getDataFolder().mkdirs();
        String time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));

        try (PrintWriter out = new PrintWriter(new FileWriter(new File(this.getDataFolder(), "egg-log.txt"), true))) {
            out.println("[" + time + "] " + message.replaceAll("&[0-9a-fk-or]", ""));
        } catch (IOException e) {
            this.getLogger().warning("Could not write egg-log.txt: " + e.getMessage());
        }
    }

    public void logAll(List<String> lines) {
        lines.forEach(this::log);
    }
}
