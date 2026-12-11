package admingui.panel.economy;

import admingui.panel.text.Messages;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BlockStateMeta;

/** /sell all, /sell hand and the /sell drop-off menu, including the sellable items inside shulker boxes. */
final class ShulkerSell {
   private ShulkerSell() {
   }

   private static final class Tally {
      int count;
      double money;
   }

   /** Copies of the main inventory slots, so a sale can be undone if the payment fails. */
   static ItemStack[] snapshot(PlayerInventory inventory) {
      ItemStack[] contents = inventory.getStorageContents();
      for (int slot = 0; slot < contents.length; slot++) {
         contents[slot] = contents[slot] == null ? null : contents[slot].clone();
      }
      return contents;
   }

   static boolean isShulker(ItemStack item) {
      return item != null && item.getType().name().endsWith("SHULKER_BOX");
   }

   /** Takes every sellable item out of a shulker box item, adding it to the tally. True if anything was taken. */
   private static boolean drain(ShopService shop, ItemStack box, Tally tally) {
      if (!isShulker(box) || !box.hasItemMeta() || !(box.getItemMeta() instanceof BlockStateMeta meta) || !meta.hasBlockState()
         || !(meta.getBlockState() instanceof ShulkerBox shulker)) {
         return false;
      }
      Inventory inside = shulker.getInventory();
      ItemStack[] contents = inside.getContents();
      boolean changed = false;
      for (int slot = 0; slot < contents.length; slot++) {
         ItemStack stack = contents[slot];
         if (stack == null || stack.getType().isAir() || isShulker(stack)) {
            continue;
         }
         double each = shop.worthOf(stack);
         if (each >= 0.0) {
            tally.money += each * stack.getAmount();
            tally.count += stack.getAmount();
            inside.setItem(slot, null);
            changed = true;
         }
      }
      if (changed) {
         meta.setBlockState(shulker);
         box.setItemMeta(meta);
      }
      return changed;
   }

   /** Pays the tally; if the payment fails the main inventory goes back to {@code before}. */
   private static void payOut(ShopService shop, Player player, Tally tally, ItemStack[] before) {
      if (tally.count <= 0) {
         Messages.send(player, "shop.nothing-to-sell");
      } else if (!shop.pay(player, tally.count, EconomyStore.round(tally.money))) {
         player.getInventory().setStorageContents(before);
      }
   }

   static void sellAll(ShopService shop, Player player) {
      PlayerInventory inventory = player.getInventory();
      ItemStack[] before = snapshot(inventory);
      int slots = inventory.getStorageContents().length;
      Tally tally = new Tally();
      for (int slot = 0; slot < slots; slot++) {
         ItemStack stack = inventory.getItem(slot);
         if (stack == null || stack.getType().isAir()) {
            continue;
         }
         double each = shop.worthOf(stack);
         if (isShulker(stack) && each < 0.0) {
            if (drain(shop, stack, tally)) {
               inventory.setItem(slot, stack);
            }
         } else if (each >= 0.0) {
            tally.money += each * stack.getAmount();
            tally.count += stack.getAmount();
            inventory.setItem(slot, null);
         }
      }
      payOut(shop, player, tally, before);
   }

   static void sellHand(ShopService shop, Player player) {
      PlayerInventory inventory = player.getInventory();
      ItemStack hand = inventory.getItemInMainHand();
      double each = shop.worthOf(hand);
      ItemStack[] before = snapshot(inventory);
      if (isShulker(hand) && each < 0.0) {
         Tally tally = new Tally();
         if (drain(shop, hand, tally)) {
            inventory.setItemInMainHand(hand);
         }
         payOut(shop, player, tally, before);
         return;
      }
      if (each < 0.0) {
         Messages.send(player, "shop.not-sellable");
         return;
      }
      int count = hand.getAmount();
      inventory.setItemInMainHand(null);
      if (!shop.pay(player, count, EconomyStore.round(each * count))) {
         inventory.setStorageContents(before);
      }
   }

   /** The /sell menu was closed: sell what sells (shulkers are emptied of sellables and handed back), return the rest. */
   static void onSellClose(ShopService shop, InventoryCloseEvent event) {
      Inventory menu = event.getInventory();
      if (!(menu.getHolder() instanceof ShopService.SellHolder) || !(event.getPlayer() instanceof Player player)) {
         return;
      }
      Tally tally = new Tally();
      List<ItemStack> giveBack = new ArrayList<>();
      List<ItemStack> original = new ArrayList<>();
      int unsellable = 0;
      for (ItemStack item : menu.getContents()) {
         if (item != null && !item.getType().isAir()) {
            original.add(item.clone());
         }
      }
      for (ItemStack item : menu.getContents()) {
         if (item == null || item.getType().isAir()) {
            continue;
         }
         double each = shop.worthOf(item);
         if (isShulker(item) && each < 0.0) {
            drain(shop, item, tally);
            giveBack.add(item);
         } else if (each >= 0.0) {
            tally.money += each * item.getAmount();
            tally.count += item.getAmount();
         } else {
            giveBack.add(item);
            unsellable += item.getAmount();
         }
      }
      menu.clear();
      if (tally.count > 0 && !shop.pay(player, tally.count, EconomyStore.round(tally.money))) {
         // the money couldn't be paid, so everything goes back as it was put in
         giveBack = original;
         unsellable = 0;
      }
      for (ItemStack item : giveBack) {
         player.getInventory().addItem(item).values().forEach(left -> player.getWorld().dropItemNaturally(player.getLocation(), left));
      }
      if (unsellable > 0) {
         Messages.send(player, "shop.returned-unsellable", "amount", String.valueOf(unsellable));
      }
   }
}
