package admingui.panel.crates;

import admingui.panel.gui.ItemBuilder;
import admingui.panel.text.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * One prize in a crate. A reward hands over its item (unless {@code give-item} is off) and runs its console
 * commands. Its chance is its weight divided by the total weight of the crate's rewards.
 */
public final class CrateReward {
   final String id;
   Rarity rarity = Rarity.COMMON;
   double weight = 10.0;
   /** What the player gets (and what menus show). Never null. */
   ItemStack item = new ItemStack(Material.CHEST);
   /** Name shown in menus, history and broadcasts. Null means the item's own name. */
   String name;
   List<String> description = new ArrayList<>();
   boolean giveItem = true;
   List<String> commands = new ArrayList<>();
   /** Can only be won once per player; after that it leaves the pool for them. */
   boolean oncePerPlayer;
   /** Announce to the whole server. Null means "if the rarity is at or above settings.broadcast-rarity". */
   Boolean broadcast;

   CrateReward(String id) {
      this.id = id;
   }

   public String id() {
      return this.id;
   }

   public Rarity rarity() {
      return this.rarity;
   }

   public double weight() {
      return this.weight;
   }

   public ItemStack item() {
      return this.item.clone();
   }

   public boolean giveItem() {
      return this.giveItem;
   }

   public List<String> commands() {
      return List.copyOf(this.commands);
   }

   public boolean oncePerPlayer() {
      return this.oncePerPlayer;
   }

   /** Name as MiniMessage/legacy text: the configured name, or the item's material name with the rarity color. */
   public String displayName() {
      if (this.name != null && !this.name.isBlank()) {
         return this.name;
      }
      String material = this.item.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
      String pretty = Character.toUpperCase(material.charAt(0)) + material.substring(1);
      return this.rarity.color() + (this.item.getAmount() > 1 ? this.item.getAmount() + "x " : "") + pretty;
   }

   /** Plain-text name for logs and history. */
   public String plainName() {
      return CrateService.plain(this.displayName());
   }

   /** The item with the reward's name, rarity and description, for menus. */
   public ItemStack icon(String... extraLore) {
      ItemBuilder builder = ItemBuilder.of(this.item).name(this.displayName()).lore(this.rarity.tag());
      for (String line : this.description) {
         builder.lore(line);
      }
      for (String line : extraLore) {
         builder.lore(line);
      }
      ItemStack icon = builder.build();
      ItemMeta meta = icon.getItemMeta();
      if (meta != null) {
         // keep the real item's own lore below ours so players can see enchantments etc.
         List<net.kyori.adventure.text.Component> lore = new ArrayList<>(meta.lore() == null ? List.of() : meta.lore());
         ItemMeta original = this.item.getItemMeta();
         if (original != null && original.lore() != null && !original.lore().isEmpty()) {
            lore.add(net.kyori.adventure.text.Component.empty());
            lore.addAll(original.lore());
         }
         meta.lore(lore);
         // ItemBuilder hides enchantments; show the real item's tooltip as it will be given
         meta.removeItemFlags(org.bukkit.inventory.ItemFlag.values());
         if (original != null) {
            meta.addItemFlags(original.getItemFlags().toArray(new org.bukkit.inventory.ItemFlag[0]));
         }
         icon.setItemMeta(meta);
      }
      return icon;
   }

   // ---------------------------------------------------------------- crates.yml

   static CrateReward load(String id, ConfigurationSection section) {
      CrateReward reward = new CrateReward(id);
      reward.rarity = Rarity.parse(section.getString("rarity"), Rarity.COMMON);
      reward.weight = Math.max(0.0, section.getDouble("weight", 10.0));
      reward.name = section.getString("name");
      reward.description = new ArrayList<>(section.getStringList("description"));
      reward.giveItem = section.getBoolean("give-item", true);
      reward.commands = new ArrayList<>(section.getStringList("commands"));
      reward.oncePerPlayer = section.getBoolean("once-per-player", false);
      reward.broadcast = section.isBoolean("broadcast") ? section.getBoolean("broadcast") : null;

      ItemStack stored = section.getItemStack("item");
      if (stored != null && !stored.getType().isAir()) {
         reward.item = stored;
      } else {
         reward.item = simpleItem(section);
      }
      return reward;
   }

   /** Builds the item from the readable form: material, amount, item-name, item-lore, enchantments, model-data. */
   private static ItemStack simpleItem(ConfigurationSection section) {
      Material material = Material.matchMaterial(section.getString("material", "CHEST"));
      if (material == null || !material.isItem() || material.isAir()) {
         material = Material.CHEST;
      }
      ItemStack item = new ItemStack(material, Math.max(1, Math.min(material.getMaxStackSize(), section.getInt("amount", 1))));
      ItemMeta meta = item.getItemMeta();
      if (meta == null) {
         return item;
      }
      String itemName = section.getString("item-name");
      if (itemName != null) {
         meta.displayName(Text.item(null, itemName));
      }
      List<String> itemLore = section.getStringList("item-lore");
      if (!itemLore.isEmpty()) {
         meta.lore(Text.itemLines(null, itemLore));
      }
      if (section.getInt("model-data", 0) > 0) {
         meta.setCustomModelData(section.getInt("model-data"));
      }
      ConfigurationSection enchants = section.getConfigurationSection("enchantments");
      if (enchants != null) {
         for (Map.Entry<String, Object> entry : enchants.getValues(false).entrySet()) {
            Enchantment enchantment = enchantment(entry.getKey());
            if (enchantment != null && entry.getValue() instanceof Number level) {
               meta.addEnchant(enchantment, Math.max(1, level.intValue()), true);
            }
         }
      }
      item.setItemMeta(meta);
      return item;
   }

   private static Enchantment enchantment(String name) {
      try {
         NamespacedKey key = NamespacedKey.fromString(name.toLowerCase(Locale.ROOT));
         return key == null ? null : Registry.ENCHANTMENT.get(key);
      } catch (RuntimeException e) {
         return null;
      }
   }

   void save(ConfigurationSection section) {
      section.set("rarity", this.rarity.name());
      section.set("weight", this.weight);
      section.set("name", this.name);
      section.set("description", this.description.isEmpty() ? null : this.description);
      section.set("item", this.item);
      section.set("give-item", this.giveItem);
      section.set("commands", this.commands.isEmpty() ? null : this.commands);
      section.set("once-per-player", this.oncePerPlayer ? true : null);
      section.set("broadcast", this.broadcast);
   }
}
