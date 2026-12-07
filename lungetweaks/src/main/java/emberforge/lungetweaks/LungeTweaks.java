package emberforge.lungetweaks;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class LungeTweaks extends JavaPlugin {
    private Object unsupportedSettings;
    private Field updateEquipmentField;
    private Boolean paperOriginal; // Paper's value before we changed it, to put back if swapping is turned off
    private BukkitTask swapTask;
    private String packAtStartup; // the lunge section the running server was started with

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        saveConfig(); // adds settings that are new in this version, keeps the user's values

        packAtStartup = lungeSnapshot();
        applyAttributeSetting(true);

        boolean lungePack = Bukkit.getServer().getDatapackManager().getEnabledPacks().stream()
            .anyMatch(p -> p.getName().contains("lungepack"));
        if (getConfig().getBoolean("lunge.enabled", true)) {
            getLogger().info("Lunge data pack: " + (lungePack ? "ENABLED" : "NOT ENABLED (check /datapack list)"));
        }

        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
            event.registrar().register("lungetweaks", "LungeTweaks settings", List.of("lunge"), new Command()));
    }

    @Override
    public void onDisable() {
        if (swapTask != null) {
            swapTask.cancel();
        }
    }

    // ---------- attribute swapping ----------

    private void applyAttributeSetting(boolean log) {
        if (swapTask != null) {
            swapTask.cancel();
            swapTask = null;
        }
        if (getConfig().getBoolean("attribute-swapping", true)) {
            if (updateEquipmentField != null || hookPaperSetting()) {
                setPaperSetting(false, log);
                // Paper can rewrite its config (e.g. /paper reload), so keep re-applying.
                swapTask = Bukkit.getScheduler().runTaskTimer(this, () -> setPaperSetting(false, false), 200L, 200L);
            }
        } else {
            if (paperOriginal != null && updateEquipmentField != null) {
                setPaperSetting(paperOriginal, false);
            }
            if (log) {
                getLogger().info("Attribute swapping: left to Paper's default (disabled in config).");
            }
        }
    }

    private boolean hookPaperSetting() {
        try {
            Class<?> global = Class.forName("io.papermc.paper.configuration.GlobalConfiguration");
            Object config = global.getMethod("get").invoke(null);
            unsupportedSettings = global.getField("unsupportedSettings").get(config);
            updateEquipmentField = unsupportedSettings.getClass().getField("updateEquipmentOnPlayerActions");
            paperOriginal = updateEquipmentField.getBoolean(unsupportedSettings);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            getLogger().warning("Could not find Paper's update-equipment-on-player-actions setting (" + e
                + "). Set it to false manually in config/paper-global.yml to allow attribute swapping.");
            return false;
        }
    }

    private void setPaperSetting(boolean value, boolean log) {
        try {
            if (updateEquipmentField.getBoolean(unsupportedSettings) != value) {
                updateEquipmentField.setBoolean(unsupportedSettings, value);
                if (!value) {
                    getLogger().info("Attribute swapping ENABLED (Paper update-equipment-on-player-actions -> false).");
                }
            } else if (log && !value) {
                getLogger().info("Attribute swapping ENABLED (Paper setting already false).");
            }
        } catch (IllegalAccessException e) {
            getLogger().warning("Could not change Paper's equipment setting: " + e);
        }
    }

    boolean attributeSwappingActive() {
        try {
            return updateEquipmentField != null && !updateEquipmentField.getBoolean(unsupportedSettings);
        } catch (IllegalAccessException e) {
            return false;
        }
    }

    // ---------- config / pack ----------

    private String lungeSnapshot() {
        ConfigurationSection s = getConfig().getConfigurationSection("lunge");
        YamlConfiguration copy = new YamlConfiguration();
        if (s != null) {
            for (String k : s.getKeys(true)) {
                if (!s.isConfigurationSection(k)) {
                    copy.set(k, s.get(k));
                }
            }
        }
        return copy.saveToString();
    }

    /** Re-reads config.yml, rebuilds the pack folder and applies what can change live. Returns true if a restart is needed. */
    boolean reload() throws Exception {
        reloadConfig();
        getConfig().options().copyDefaults(true);
        applyAttributeSetting(false);
        Path dataDir = getDataFolder().toPath();
        LungePack.write(LungePack.loadConfig(dataDir), dataDir.resolve("lungepack"));
        return !lungeSnapshot().equals(packAtStartup);
    }

    // ---------- /lungetweaks ----------

    private final class Command implements BasicCommand {
        @Override
        public void execute(CommandSourceStack source, String[] args) {
            CommandSender s = source.getSender();
            String sub = args.length > 0 ? args[0].toLowerCase() : "info";
            switch (sub) {
                case "reload" -> {
                    try {
                        boolean restart = reload();
                        s.sendMessage(Component.text("LungeTweaks config reloaded. Attribute swapping is now "
                            + (attributeSwappingActive() ? "on" : "off") + ".", NamedTextColor.GREEN));
                        if (restart) {
                            s.sendMessage(Component.text("Your Lunge changes are saved but need a server restart to take effect "
                                + "(Minecraft only loads enchantments at startup).", NamedTextColor.YELLOW));
                        }
                    } catch (Exception e) {
                        s.sendMessage(Component.text("Reload failed: " + e.getMessage() + " (check config.yml for typos)", NamedTextColor.RED));
                        getLogger().warning("Reload failed: " + e);
                    }
                }
                case "info" -> info(s);
                default -> s.sendMessage(Component.text("Usage: /lungetweaks [info|reload]", NamedTextColor.RED));
            }
        }

        private void info(CommandSender s) {
            ConfigurationSection c = getConfig().getConfigurationSection("lunge");
            s.sendMessage(Component.text("LungeTweaks v" + getPluginMeta().getVersion(), NamedTextColor.GOLD));
            line(s, "Attribute swapping", attributeSwappingActive() ? "on" : "off");
            if (c == null || !c.getBoolean("enabled", true)) {
                line(s, "Lunge", "vanilla (lunge.enabled: false)");
                return;
            }
            line(s, "Max level", c.getInt("max-level"));
            line(s, "Hunger", c.getDouble("hunger.exhaustion") + " + " + c.getDouble("hunger.exhaustion-per-level")
                + "/level exhaustion, min food " + c.getInt("hunger.min-food"));
            line(s, "Durability cost", c.getInt("durability-cost"));
            line(s, "Push", c.getDouble("push.strength") + " + " + c.getDouble("push.strength-per-level") + "/level"
                + (c.getBoolean("push.follow-look-vertical") ? " (follows look)" : ""));
            line(s, "Allowed while riding / gliding / in water", c.getBoolean("allow-while-riding") + " / "
                + c.getBoolean("allow-while-gliding") + " / " + c.getBoolean("allow-in-water"));
            if (!lungeSnapshot().equals(packAtStartup)) {
                s.sendMessage(Component.text("Lunge settings changed since startup: restart to apply them.", NamedTextColor.YELLOW));
            }
        }

        private void line(CommandSender s, String key, Object value) {
            s.sendMessage(Component.text(key + ": ", NamedTextColor.YELLOW).append(Component.text(String.valueOf(value), NamedTextColor.WHITE)));
        }

        @Override
        public Collection<String> suggest(CommandSourceStack source, String[] args) {
            return args.length <= 1 ? List.of("info", "reload") : List.of();
        }

        @Override
        public String permission() {
            return "lungetweaks.admin";
        }
    }
}
