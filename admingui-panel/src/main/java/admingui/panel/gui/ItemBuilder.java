package admingui.panel.gui;

import admingui.panel.text.Text;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

/** Fluent item creation. Names and lore accept MiniMessage and legacy {@code &} codes. */
public final class ItemBuilder {
   private final ItemStack item;
   private final List<Component> lore = new ArrayList<>();
   private Player viewer;
   private Component name;
   private boolean glow;
   private Integer modelData;
   private OfflinePlayer skullOwner;

   private ItemBuilder(ItemStack item) {
      this.item = item;
   }

   public static ItemBuilder of(Material material) {
      return new ItemBuilder(new ItemStack(material == null || material.isAir() ? Material.STONE : material));
   }

   public static ItemBuilder of(ItemStack item) {
      return new ItemBuilder(item.clone());
   }

   /** Material by name from a config, falling back to {@code fallback} if the name is wrong. */
   public static ItemBuilder of(String material, Material fallback) {
      Material parsed = material == null ? null : Material.matchMaterial(material);
      return of(parsed == null || !parsed.isItem() ? fallback : parsed);
   }

   /** Fills PlaceholderAPI placeholders for this player in the name and lore added after this call. */
   public ItemBuilder viewer(Player viewer) {
      this.viewer = viewer;
      return this;
   }

   public ItemBuilder name(String text, String... placeholders) {
      this.name = Text.item(this.viewer, text, placeholders);
      return this;
   }

   public ItemBuilder name(Component name) {
      this.name = name;
      return this;
   }

   public ItemBuilder lore(String line, String... placeholders) {
      this.lore.add(Text.item(this.viewer, line, placeholders));
      return this;
   }

   public ItemBuilder lore(List<String> lines, String... placeholders) {
      for (String line : lines) {
         this.lore(line, placeholders);
      }
      return this;
   }

   public ItemBuilder loreComponent(Component line) {
      this.lore.add(line);
      return this;
   }

   public ItemBuilder amount(int amount) {
      this.item.setAmount(Math.max(1, Math.min(amount, this.item.getMaxStackSize())));
      return this;
   }

   public ItemBuilder glow(boolean glow) {
      this.glow = glow;
      return this;
   }

   public ItemBuilder modelData(Integer modelData) {
      this.modelData = modelData;
      return this;
   }

   public ItemBuilder skull(OfflinePlayer owner) {
      this.skullOwner = owner;
      return this;
   }

   public ItemStack build() {
      ItemMeta meta = this.item.getItemMeta();
      if (meta == null) {
         return this.item;
      }

      if (this.name != null) {
         meta.displayName(this.name);
      }
      if (!this.lore.isEmpty()) {
         meta.lore(this.lore);
      }
      if (this.glow) {
         meta.addEnchant(Enchantment.UNBREAKING, 1, true);
      }
      if (this.modelData != null && this.modelData > 0) {
         meta.setCustomModelData(this.modelData);
      }
      if (this.skullOwner != null && meta instanceof SkullMeta skull) {
         skull.setOwningPlayer(this.skullOwner);
      }
      meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
      this.item.setItemMeta(meta);
      return this.item;
   }
}
