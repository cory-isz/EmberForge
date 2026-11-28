package emberforge.lungetweaks;

import java.lang.reflect.Field;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

public final class LungeTweaks extends JavaPlugin {
    private boolean attributeSwapping;
    private Object unsupportedSettings;
    private Field updateEquipmentField;

    public void onEnable() {
        this.saveDefaultConfig();
        this.attributeSwapping = this.getConfig().getBoolean("attribute-swapping", true);
        if (this.attributeSwapping) {
            if (this.hookPaperSetting()) {
                this.applyAttributeSwapping(true);
                Bukkit.getScheduler().runTaskTimer(this, () -> this.applyAttributeSwapping(false), 200L, 200L);
            }
        } else {
            this.getLogger().info("Attribute swapping: left to Paper's default (disabled in config).");
        }

        boolean lungePack = Bukkit.getServer().getDatapackManager().getEnabledPacks().stream().anyMatch(p -> p.getName().contains("lungepack"));
        this.getLogger().info("No-hunger Lunge data pack: " + (lungePack ? "ENABLED" : "NOT ENABLED (check /datapack list)"));
    }

    private boolean hookPaperSetting() {
        try {
            Class<?> global = Class.forName("io.papermc.paper.configuration.GlobalConfiguration");
            Object config = global.getMethod("get").invoke(null);
            this.unsupportedSettings = global.getField("unsupportedSettings").get(config);
            this.updateEquipmentField = this.unsupportedSettings.getClass().getField("updateEquipmentOnPlayerActions");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            this.getLogger()
                .warning(
                    "Could not find Paper's update-equipment-on-player-actions setting ("
                        + e
                        + "). Set it to false manually in config/paper-global.yml to allow attribute swapping."
                );
            return false;
        }
    }

    private void applyAttributeSwapping(boolean log) {
        try {
            if (this.updateEquipmentField.getBoolean(this.unsupportedSettings)) {
                this.updateEquipmentField.setBoolean(this.unsupportedSettings, false);
                this.getLogger().info("Attribute swapping ENABLED (Paper update-equipment-on-player-actions -> false).");
            } else if (log) {
                this.getLogger().info("Attribute swapping ENABLED (Paper setting already false).");
            }
        } catch (IllegalAccessException e) {
            this.getLogger().warning("Could not change Paper's equipment setting: " + e);
        }
    }
}
