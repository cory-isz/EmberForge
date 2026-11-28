package admingui.panel.auction;

import java.util.UUID;
import org.bukkit.inventory.ItemStack;

/** One item for sale. The item is held by the auction house (it left the seller's inventory when listed). */
public record Listing(UUID id, UUID seller, String sellerName, ItemStack item, double price, long listedAt, long expiresAt) {
   public boolean expired(long now) {
      return now >= this.expiresAt;
   }

   public ItemStack itemCopy() {
      return this.item.clone();
   }
}
