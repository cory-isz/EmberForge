package admingui.panel.crates;

import admingui.panel.gui.ItemBuilder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Key items. A key is recognised only by hidden plugin data (its key id plus a signature made with this server's
 * secret), never by its name, material or lore. A renamed key still works; a look-alike made by renaming a
 * tripwire hook, or a key copied from another server or edited with commands, does not.
 */
final class KeyItems {
   private final NamespacedKey idTag;
   private final NamespacedKey signatureTag;
   private final byte[] secret;

   KeyItems(JavaPlugin plugin, String secret) {
      this.idTag = new NamespacedKey(plugin, "crate_key");
      this.signatureTag = new NamespacedKey(plugin, "crate_key_sig");
      this.secret = secret.getBytes(StandardCharsets.UTF_8);
   }

   String signature(String keyId) {
      try {
         Mac mac = Mac.getInstance("HmacSHA256");
         mac.init(new SecretKeySpec(this.secret, "HmacSHA256"));
         byte[] digest = mac.doFinal(("crate-key:" + keyId).getBytes(StandardCharsets.UTF_8));
         return Base64.getUrlEncoder().withoutPadding().encodeToString(digest).substring(0, 22);
      } catch (GeneralSecurityException e) {
         throw new IllegalStateException("HmacSHA256 is not available", e);
      }
   }

   /** {@code amount} key items (one stack, capped at the material's stack size). */
   ItemStack create(CrateKey key, int amount) {
      ItemStack item = ItemBuilder.of(key.material).name(key.name).lore(key.lore).glow(key.glow).modelData(key.modelData).build();
      ItemMeta meta = item.getItemMeta();
      PersistentDataContainer data = meta.getPersistentDataContainer();
      data.set(this.idTag, PersistentDataType.STRING, key.id);
      data.set(this.signatureTag, PersistentDataType.STRING, this.signature(key.id));
      item.setItemMeta(meta);
      item.setAmount(Math.max(1, Math.min(amount, item.getMaxStackSize())));
      return item;
   }

   /** The key id of a genuine key item, or null for anything else (including fakes with a wrong signature). */
   String keyId(ItemStack item) {
      if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
         return null;
      }
      PersistentDataContainer data = item.getItemMeta().getPersistentDataContainer();
      String id = data.get(this.idTag, PersistentDataType.STRING);
      String signature = data.get(this.signatureTag, PersistentDataType.STRING);
      if (id == null || signature == null) {
         return null;
      }
      byte[] expected = this.signature(id).getBytes(StandardCharsets.UTF_8);
      return MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.UTF_8)) ? id : null;
   }

   /** True if the item carries key data at all (genuine or not), so it can be kept out of crafting etc. */
   boolean looksLikeKey(ItemStack item) {
      return item != null && item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(this.idTag, PersistentDataType.STRING);
   }

   /** How many genuine {@code keyId} keys are in the player's main inventory (hotbar included, not armor/offhand). */
   int count(PlayerInventory inventory, String keyId) {
      int count = 0;
      for (ItemStack stack : inventory.getStorageContents()) {
         if (keyId.equals(this.keyId(stack))) {
            count += stack.getAmount();
         }
      }
      return count;
   }

   /** Removes up to {@code amount} genuine {@code keyId} keys, the held stack first. Returns how many were taken. */
   int take(PlayerInventory inventory, String keyId, int amount) {
      int taken = 0;
      int held = inventory.getHeldItemSlot();
      taken += this.takeFrom(inventory, held, keyId, amount);
      int slots = inventory.getStorageContents().length;
      for (int slot = 0; slot < slots && taken < amount; slot++) {
         if (slot != held) {
            taken += this.takeFrom(inventory, slot, keyId, amount - taken);
         }
      }
      return taken;
   }

   private int takeFrom(Inventory inventory, int slot, String keyId, int amount) {
      ItemStack stack = inventory.getItem(slot);
      if (amount <= 0 || !keyId.equals(this.keyId(stack))) {
         return 0;
      }
      int take = Math.min(amount, stack.getAmount());
      if (take >= stack.getAmount()) {
         inventory.setItem(slot, null);
      } else {
         stack.setAmount(stack.getAmount() - take);
         inventory.setItem(slot, stack);
      }
      return take;
   }
}
