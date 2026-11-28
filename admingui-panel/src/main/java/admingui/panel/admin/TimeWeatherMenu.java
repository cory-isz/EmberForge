package admingui.panel.admin;

import admingui.panel.gui.Gui;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.text.Messages;
import org.bukkit.GameRule;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** Time and weather for the world you're in. */
public final class TimeWeatherMenu extends Menu {
   private final Menu parent;

   public TimeWeatherMenu(Player viewer, Menu parent) {
      super(viewer, 3, Messages.get(viewer, "tools.menu.timeweather"));
      this.parent = parent;
   }

   private void time(int slot, Material icon, String name, long ticks) {
      this.set(slot, ItemBuilder.of(icon).name("&e" + name).lore("&7Set the time to " + name.toLowerCase()).build(), c -> {
         this.viewer.getWorld().setTime(ticks);
         Tools.ok(this.viewer, "Time set to " + name.toLowerCase() + ".");
      });
   }

   @Override
   protected void render() {
      World w = this.viewer.getWorld();
      this.time(10, Material.SUNFLOWER, "Morning", 0);
      this.time(11, Material.GLOWSTONE, "Noon", 6000);
      this.time(12, Material.ORANGE_DYE, "Sunset", 12000);
      this.time(13, Material.BLACK_DYE, "Night", 13000);
      this.time(14, Material.ENDER_EYE, "Midnight", 18000);
      this.set(15, ItemBuilder.of(Material.WATER_BUCKET).name("&bWeather: &f" + (w.isThundering() ? "Thunder" : w.hasStorm() ? "Rain" : "Clear"))
         .lore("&eLeft: clear  &eRight: rain").lore("&eShift: thunder").build(), c -> {
         if (c.shift()) {
            w.setStorm(true);
            w.setThundering(true);
         } else if (c.right()) {
            w.setStorm(true);
            w.setThundering(false);
         } else {
            w.setStorm(false);
            w.setThundering(false);
            w.setClearWeatherDuration(20 * 60 * 20);
         }
         this.refresh();
      });
      boolean cycle = Boolean.TRUE.equals(w.getGameRuleValue(GameRule.DO_DAYLIGHT_CYCLE));
      this.set(16, ItemBuilder.of(Material.CLOCK).name("&6Daylight cycle: " + (cycle ? "&aON" : "&cOFF")).lore("&eClick to toggle").build(), c -> {
         w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, !cycle);
         this.refresh();
      });
      this.set(22, Gui.back(), c -> this.parent.open());
      this.fillEmpty(Gui.filler());
   }
}
