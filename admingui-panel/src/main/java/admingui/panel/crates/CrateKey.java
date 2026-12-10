package admingui.panel.crates;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

/** A kind of key: how it looks, and how it is bought from and sold back to the shop. */
public final class CrateKey {
   /** One shop offer: {@code amount} keys for {@code price}. */
   public record Bundle(int amount, double price) {
   }

   final String id;
   String name;
   List<String> lore = new ArrayList<>();
   Material material = Material.TRIPWIRE_HOOK;
   int modelData;
   boolean glow = true;

   boolean buyEnabled = true;
   double buyPrice = 1000.0;
   /** Extra offers besides a single key, e.g. 5 keys for a discount. */
   List<Bundle> bundles = new ArrayList<>();

   boolean sellEnabled;
   double sellPrice;
   /** Most keys sold in one sale. */
   int maxPerSale = 64;
   /** Most keys one player may sell per day (server time), 0 for no limit. */
   int maxPerDay;

   CrateKey(String id) {
      this.id = id;
      this.name = "<yellow><bold>" + id + " key";
   }

   public String id() {
      return this.id;
   }

   public String name() {
      return this.name;
   }

   public boolean buyable() {
      return this.buyEnabled && this.buyPrice >= 0.0;
   }

   public boolean sellable() {
      return this.sellEnabled && this.sellPrice >= 0.0;
   }

   public double buyPrice() {
      return this.buyPrice;
   }

   public double sellPrice() {
      return this.sellPrice;
   }

   /** Every buy offer: a single key first, then the bundles. */
   public List<Bundle> offers() {
      List<Bundle> offers = new ArrayList<>();
      if (this.buyable()) {
         offers.add(new Bundle(1, this.buyPrice));
         for (Bundle bundle : this.bundles) {
            if (bundle.amount() > 1 && bundle.price() >= 0.0) {
               offers.add(bundle);
            }
         }
      }
      return offers;
   }

   static CrateKey load(String id, ConfigurationSection section) {
      CrateKey key = new CrateKey(id);
      key.name = section.getString("name", key.name);
      key.lore = new ArrayList<>(section.getStringList("lore"));
      Material material = Material.matchMaterial(section.getString("material", "TRIPWIRE_HOOK"));
      key.material = material == null || !material.isItem() || material.isAir() ? Material.TRIPWIRE_HOOK : material;
      key.modelData = Math.max(0, section.getInt("model-data", 0));
      key.glow = section.getBoolean("glow", true);
      key.buyEnabled = section.getBoolean("buy.enabled", true);
      key.buyPrice = section.getDouble("buy.price", 1000.0);
      key.bundles = new ArrayList<>();
      for (Map<?, ?> raw : section.getMapList("buy.bundles")) {
         int amount = raw.get("amount") instanceof Number n ? n.intValue() : 0;
         double price = raw.get("price") instanceof Number n ? n.doubleValue() : -1.0;
         if (amount > 1 && price >= 0.0) {
            key.bundles.add(new Bundle(Math.min(amount, 2304), price));
         }
      }
      key.sellEnabled = section.getBoolean("sell.enabled", false);
      key.sellPrice = section.getDouble("sell.price", 0.0);
      key.maxPerSale = Math.max(1, section.getInt("sell.max-per-sale", 64));
      key.maxPerDay = Math.max(0, section.getInt("sell.max-per-day", 0));
      return key;
   }

   void save(ConfigurationSection section) {
      section.set("name", this.name);
      section.set("lore", this.lore);
      section.set("material", this.material.name());
      section.set("model-data", this.modelData);
      section.set("glow", this.glow);
      section.set("buy.enabled", this.buyEnabled);
      section.set("buy.price", this.buyPrice);
      List<Map<String, Object>> bundles = new ArrayList<>();
      for (Bundle bundle : this.bundles) {
         bundles.add(Map.of("amount", bundle.amount(), "price", bundle.price()));
      }
      section.set("buy.bundles", bundles);
      section.set("sell.enabled", this.sellEnabled);
      section.set("sell.price", this.sellPrice);
      section.set("sell.max-per-sale", this.maxPerSale);
      section.set("sell.max-per-day", this.maxPerDay);
   }
}
