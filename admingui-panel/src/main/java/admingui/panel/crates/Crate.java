package admingui.panel.crates;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;

/** A crate: what it looks like, which key opens it, what it can give and where it stands in the world. */
public final class Crate {
   public enum Animation {
      /** Items scroll sideways and slow down on the prize. */
      ROULETTE,
      /** The middle slot flicks through items and slows down on the prize. */
      SHUFFLE,
      /** The prize is shown straight away. */
      INSTANT;

      Animation next() {
         return values()[(this.ordinal() + 1) % values().length];
      }
   }

   /** What clicking a physical crate does. */
   public enum ClickAction {
      OPEN,
      PREVIEW,
      NOTHING;

      ClickAction next() {
         return values()[(this.ordinal() + 1) % values().length];
      }
   }

   /** A block in the world, by world name so it survives unloaded worlds. */
   public record Spot(String world, int x, int y, int z) {
      static Spot of(Block block) {
         return new Spot(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
      }

      static Spot parse(String text) {
         String[] parts = text.split(",");
         if (parts.length != 4) {
            return null;
         }
         try {
            return new Spot(parts[0], Integer.parseInt(parts[1].trim()), Integer.parseInt(parts[2].trim()), Integer.parseInt(parts[3].trim()));
         } catch (NumberFormatException e) {
            return null;
         }
      }

      World bukkitWorld() {
         return Bukkit.getWorld(this.world);
      }

      /** True if the world is loaded and the chunk with this block is loaded (never loads anything). */
      boolean loaded() {
         World world = this.bukkitWorld();
         return world != null && world.isChunkLoaded(this.x >> 4, this.z >> 4);
      }

      Location center() {
         return new Location(this.bukkitWorld(), this.x + 0.5, this.y, this.z + 0.5);
      }

      @Override
      public String toString() {
         return this.world + "," + this.x + "," + this.y + "," + this.z;
      }
   }

   final String id;
   String name;
   List<String> description = new ArrayList<>();
   Material icon = Material.CHEST;
   int modelData;
   String keyId;
   boolean enabled = true;
   /** Extra permission needed to open, blank for none. */
   String permission = "";
   final Map<String, CrateReward> rewards = new LinkedHashMap<>();

   Animation animation = Animation.ROULETTE;
   /** Seconds the animation runs. */
   double duration = 4.0;
   String tickSound = "block.note_block.hat";
   /** Blank means the prize's rarity sound. */
   String winSound = "";

   List<String> hologram = new ArrayList<>();
   double hologramHeight = 1.4;
   /** Particle name, blank for none. */
   String particle = "";
   ClickAction leftClick = ClickAction.PREVIEW;
   ClickAction rightClick = ClickAction.OPEN;
   final List<Spot> locations = new ArrayList<>();

   Crate(String id) {
      this.id = id;
      this.name = "<gold><bold>" + id;
      this.keyId = id;
   }

   public String id() {
      return this.id;
   }

   public String name() {
      return this.name;
   }

   public boolean enabled() {
      return this.enabled;
   }

   public String keyId() {
      return this.keyId;
   }

   public List<CrateReward> rewards() {
      return List.copyOf(this.rewards.values());
   }

   public List<Spot> locations() {
      return List.copyOf(this.locations);
   }

   public Animation animation() {
      return this.animation;
   }

   int durationTicks() {
      return (int)Math.round(Math.max(0.0, Math.min(30.0, this.duration)) * 20.0);
   }

   /** Rewards that can be won (weight above 0), sorted rarest first. */
   List<CrateReward> sortedRewards() {
      List<CrateReward> list = new ArrayList<>(this.rewards.values());
      list.sort((a, b) -> a.rarity != b.rarity ? b.rarity.compareTo(a.rarity) : Double.compare(a.weight, b.weight));
      return list;
   }

   double totalWeight() {
      double total = 0.0;
      for (CrateReward reward : this.rewards.values()) {
         total += Math.max(0.0, reward.weight);
      }
      return total;
   }

   /** Chance of {@code reward} in percent, out of the crate's whole pool. */
   double chance(CrateReward reward) {
      double total = this.totalWeight();
      return total <= 0.0 ? 0.0 : Math.max(0.0, reward.weight) / total * 100.0;
   }

   static Crate load(String id, ConfigurationSection section) {
      Crate crate = new Crate(id);
      crate.name = section.getString("name", crate.name);
      crate.description = new ArrayList<>(section.getStringList("description"));
      Material icon = Material.matchMaterial(section.getString("icon", "CHEST"));
      crate.icon = icon == null || !icon.isItem() || icon.isAir() ? Material.CHEST : icon;
      crate.modelData = Math.max(0, section.getInt("model-data", 0));
      crate.keyId = section.getString("key", id).toLowerCase(Locale.ROOT);
      crate.enabled = section.getBoolean("enabled", true);
      crate.permission = section.getString("permission", "");
      crate.animation = parse(Animation.class, section.getString("animation.type"), Animation.ROULETTE);
      crate.duration = Math.max(0.0, Math.min(30.0, section.getDouble("animation.duration", 4.0)));
      crate.tickSound = section.getString("animation.tick-sound", crate.tickSound);
      crate.winSound = section.getString("animation.win-sound", "");
      crate.hologram = new ArrayList<>(section.getStringList("hologram.lines"));
      crate.hologramHeight = section.getDouble("hologram.height", 1.4);
      crate.particle = section.getString("particle", "");
      crate.leftClick = parse(ClickAction.class, section.getString("left-click"), ClickAction.PREVIEW);
      crate.rightClick = parse(ClickAction.class, section.getString("right-click"), ClickAction.OPEN);
      for (String text : section.getStringList("locations")) {
         Spot spot = Spot.parse(text);
         if (spot != null && !crate.locations.contains(spot)) {
            crate.locations.add(spot);
         }
      }
      ConfigurationSection rewards = section.getConfigurationSection("rewards");
      if (rewards != null) {
         for (String rewardId : rewards.getKeys(false)) {
            ConfigurationSection reward = rewards.getConfigurationSection(rewardId);
            if (reward != null) {
               crate.rewards.put(rewardId.toLowerCase(Locale.ROOT), CrateReward.load(rewardId.toLowerCase(Locale.ROOT), reward));
            }
         }
      }
      return crate;
   }

   void save(ConfigurationSection section) {
      section.set("name", this.name);
      section.set("description", this.description);
      section.set("icon", this.icon.name());
      section.set("model-data", this.modelData);
      section.set("key", this.keyId);
      section.set("enabled", this.enabled);
      section.set("permission", this.permission);
      section.set("animation.type", this.animation.name());
      section.set("animation.duration", this.duration);
      section.set("animation.tick-sound", this.tickSound);
      section.set("animation.win-sound", this.winSound);
      section.set("hologram.lines", this.hologram);
      section.set("hologram.height", this.hologramHeight);
      section.set("particle", this.particle);
      section.set("left-click", this.leftClick.name());
      section.set("right-click", this.rightClick.name());
      section.set("locations", this.locations.stream().map(Spot::toString).toList());
      ConfigurationSection rewards = section.createSection("rewards");
      for (CrateReward reward : this.rewards.values()) {
         reward.save(rewards.createSection(reward.id));
      }
   }

   static <E extends Enum<E>> E parse(Class<E> type, String name, E fallback) {
      if (name == null) {
         return fallback;
      }
      try {
         return Enum.valueOf(type, name.trim().toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException e) {
         return fallback;
      }
   }
}
