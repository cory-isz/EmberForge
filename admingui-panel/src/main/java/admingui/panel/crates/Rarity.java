package admingui.panel.crates;

import java.util.Locale;
import org.bukkit.Material;

/** Reward rarity: its color, the glass shown around it in menus and the sound played when it is won. */
public enum Rarity {
   COMMON("Common", "<gray>", Material.LIGHT_GRAY_STAINED_GLASS_PANE, "entity.experience_orb.pickup"),
   UNCOMMON("Uncommon", "<green>", Material.LIME_STAINED_GLASS_PANE, "entity.player.levelup"),
   RARE("Rare", "<blue>", Material.BLUE_STAINED_GLASS_PANE, "entity.player.levelup"),
   EPIC("Epic", "<dark_purple>", Material.PURPLE_STAINED_GLASS_PANE, "ui.toast.challenge_complete"),
   LEGENDARY("Legendary", "<gold>", Material.ORANGE_STAINED_GLASS_PANE, "ui.toast.challenge_complete"),
   MYTHIC("Mythic", "<red>", Material.RED_STAINED_GLASS_PANE, "entity.ender_dragon.growl");

   private final String label;
   private final String color;
   private final Material pane;
   private final String sound;

   Rarity(String label, String color, Material pane, String sound) {
      this.label = label;
      this.color = color;
      this.pane = pane;
      this.sound = sound;
   }

   public String label() {
      return this.label;
   }

   /** MiniMessage color tag, e.g. {@code <gold>}. */
   public String color() {
      return this.color;
   }

   /** The rarity's name in its color and bold, e.g. {@code <gold><bold>LEGENDARY}. */
   public String tag() {
      return this.color + "<bold>" + this.label.toUpperCase(Locale.ROOT) + "</bold>";
   }

   public Material pane() {
      return this.pane;
   }

   public String sound() {
      return this.sound;
   }

   public Rarity next() {
      return values()[(this.ordinal() + 1) % values().length];
   }

   /** Parses a rarity name, falling back to {@code fallback} for anything unknown. */
   public static Rarity parse(String name, Rarity fallback) {
      if (name == null) {
         return fallback;
      }
      try {
         return valueOf(name.trim().toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException e) {
         return fallback;
      }
   }
}
