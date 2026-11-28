package admingui.panel.settings;

import admingui.panel.gui.Gui;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.text.Messages;
import admingui.panel.text.Text;
import admingui.panel.tpa.TpaService;
import java.util.Locale;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/** /settings: per-player toggles. Each button flips (or cycles) one setting; right-click cycles backwards. */
public final class SettingsMenu extends Menu {
   private final PlayerSettings settings;

   public SettingsMenu(Player viewer, PlayerSettings settings) {
      super(viewer, 3, Text.parse(viewer, Messages.raw("settings.menu.title")));
      this.settings = settings;
   }

   @Override
   protected void render() {
      java.util.UUID id = this.viewer.getUniqueId();

      boolean mobs = this.settings.mobSpawns(id);
      this.toggle(10, "mobs", mobs ? Material.ZOMBIE_HEAD : Material.SKELETON_SKULL, mobs, "adminpanel.settings.mobspawn",
         () -> this.settings.setMobSpawns(this.viewer, !mobs));

      PlayerSettings.Weather weather = this.settings.weather(id);
      Material weatherIcon = switch (weather) {
         case CLEAR -> Material.SUNFLOWER;
         case RAIN -> Material.WATER_BUCKET;
         default -> Material.GRASS_BLOCK;
      };
      this.cycle(12, "weather", weatherIcon, weather, "adminpanel.settings.weather",
         back -> this.settings.setWeather(this.viewer, step(weather, back)));

      PlayerSettings.Time time = this.settings.time(id);
      Material timeIcon = switch (time) {
         case DAY, NOON -> Material.GLOWSTONE;
         case SUNSET -> Material.ORANGE_CANDLE;
         case NIGHT -> Material.BLACK_CANDLE;
         default -> Material.CLOCK;
      };
      this.cycle(13, "time", timeIcon, time, "adminpanel.settings.time", back -> this.settings.setTime(this.viewer, step(time, back)));

      TpaService tpa = TpaService.get();
      if (tpa != null) {
         boolean accepting = tpa.accepting(id);
         this.toggle(14, "tpa", accepting ? Material.ENDER_PEARL : Material.ENDER_EYE, accepting, "adminpanel.tpa",
            () -> tpa.toggle(this.viewer));
      }

      boolean teamRtp = this.settings.teamRtp(id);
      this.toggle(16, "team-rtp", teamRtp ? Material.LIME_BANNER : Material.GRAY_BANNER, teamRtp, "adminpanel.settings.teamrtp",
         () -> this.settings.setTeamRtp(this.viewer, !teamRtp));

      this.set(this.size() - 1, Gui.close(), click -> this.close());
      this.fillEmpty(ItemBuilder.of(Material.GRAY_STAINED_GLASS_PANE).name(" ").build());
   }

   private boolean allowed(String permission) {
      return this.viewer.hasPermission(permission);
   }

   private void toggle(int slot, String key, Material icon, boolean on, String permission, Runnable flip) {
      boolean allowed = this.allowed(permission);
      this.set(slot, ItemBuilder.of(icon)
         .name(Messages.raw("settings." + key + ".name"))
         .lore(Messages.rawList("settings." + key + ".lore"))
         .lore("")
         .lore(Messages.raw(on ? "settings.enabled" : "settings.disabled"))
         .lore(Messages.raw(allowed ? "settings.click-toggle" : "settings.locked"))
         .glow(on)
         .build(), click -> {
         if (allowed) {
            flip.run();
            this.click();
            this.refresh();
         }
      });
   }

   private void cycle(int slot, String key, Material icon, Enum<?> current, String permission, java.util.function.Consumer<Boolean> step) {
      boolean allowed = this.allowed(permission);
      ItemBuilder item = ItemBuilder.of(icon)
         .name(Messages.raw("settings." + key + ".name"))
         .lore(Messages.rawList("settings." + key + ".lore"))
         .lore("");
      for (Enum<?> option : current.getDeclaringClass().getEnumConstants()) {
         String label = Messages.raw("settings." + key + ".options." + option.name().toLowerCase(Locale.ROOT));
         item.lore(Messages.raw(option == current ? "settings.option-selected" : "settings.option"), "!option", label);
      }
      item.lore("").lore(Messages.raw(allowed ? "settings.click-cycle" : "settings.locked"));
      this.set(slot, item.glow(current.ordinal() != 0).build(), click -> {
         if (allowed) {
            step.accept(click.right());
            this.click();
            this.refresh();
         }
      });
   }

   private static <E extends Enum<E>> E step(E current, boolean back) {
      E[] values = current.getDeclaringClass().getEnumConstants();
      int next = (current.ordinal() + (back ? values.length - 1 : 1)) % values.length;
      return values[next];
   }

   private void click() {
      this.viewer.playSound(this.viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.6F, 1.2F);
   }
}
