package admingui.panel.economy;

import admingui.panel.gui.Gui;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.hooks.VaultHook;
import admingui.panel.text.Messages;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Pick how many of a shop item to buy or sell (-10/-1/+1/+10 stacks of the item's amount, reset, max). */
final class AmountMenu extends Menu {
   /** 36 stacks of 64: a full inventory. */
   private static final int MAX_ITEMS = 2304;
   private final ShopService shop;
   private final ShopService.ShopItem item;
   private final Menu parent;
   private final boolean selling;
   private int count;

   private AmountMenu(ShopService shop, Player viewer, ShopService.ShopItem item, Menu parent, boolean selling) {
      super(viewer, 3, Messages.get(viewer, selling ? "shop.amount.sell-title" : "shop.amount.buy-title", "item", ShopService.pretty(item.material())));
      this.shop = shop;
      this.item = item;
      this.parent = parent;
      this.selling = selling;
      this.count = selling ? Math.max(1, Math.min(item.amount(), this.held())) : item.amount();
   }

   /** Opens the picker for a plain left (buy) or right (sell) click. False if the click isn't one the picker handles. */
   static boolean handle(ShopService shop, Player viewer, ShopService.ShopItem item, Menu.Click click, Menu parent) {
      if (item == null || item.isCommand() || click.shift()) {
         return false;
      }
      boolean selling = click.right();
      if (selling ? !item.sellable() : !item.buyable()) {
         return false;
      }
      new AmountMenu(shop, viewer, item, parent, selling).open();
      return true;
   }

   private int step() {
      return Math.max(1, this.item.amount());
   }

   /** How many sellable items of this type the viewer carries. */
   private int held() {
      int held = 0;
      for (ItemStack stack : this.viewer.getInventory().getStorageContents()) {
         if (stack != null && stack.getType() == this.item.material() && this.shop.worthOf(stack) >= 0.0) {
            held += stack.getAmount();
         }
      }
      return held;
   }

   private int freeSpace() {
      int maxStack = this.item.material().getMaxStackSize();
      int free = 0;
      for (ItemStack stack : this.viewer.getInventory().getStorageContents()) {
         if (stack == null || stack.getType() == Material.AIR) {
            free += maxStack;
         } else if (stack.getType() == this.item.material() && ShopService.plain(stack)) {
            free += Math.max(0, maxStack - stack.getAmount());
         }
      }
      return free;
   }

   private int minCount() {
      return this.selling ? 1 : this.step();
   }

   private int maxCount() {
      return this.selling ? Math.max(1, this.held()) : Math.max(this.step(), MAX_ITEMS / this.step() * this.step());
   }

   /** Buying goes in whole shop amounts (e.g. 16 at a time); selling can be any number. */
   private void setCount(int count) {
      if (!this.selling) {
         count = count / this.step() * this.step();
      }
      this.count = Math.max(this.minCount(), Math.min(this.maxCount(), count));
   }

   private double total() {
      return this.selling ? this.item.sell() / this.step() * this.count : this.item.buy() * (this.count / this.step());
   }

   private static String fmt(double money) {
      return VaultHook.format(EconomyStore.round(money));
   }

   @Override
   protected void render() {
      this.setCount(this.count);
      String name = ShopService.pretty(this.item.material());
      String count = String.valueOf(this.count);
      String price = fmt(this.total());
      int step = this.step();

      this.set(4, ItemBuilder.of(Material.GOLD_INGOT)
         .name(Messages.raw("shop.balance-name"), "balance", VaultHook.format(VaultHook.balance(this.viewer)))
         .build());
      this.set(10, this.stepButton(Material.RED_CONCRETE, false, step * 10), click -> this.change(-step * 10));
      this.set(11, this.stepButton(Material.RED_STAINED_GLASS_PANE, false, step), click -> this.change(-step));
      this.set(15, this.stepButton(Material.LIME_STAINED_GLASS_PANE, true, step), click -> this.change(step));
      this.set(16, this.stepButton(Material.LIME_CONCRETE, true, step * 10), click -> this.change(step * 10));
      this.set(13, ItemBuilder.of(this.item.material())
         .amount(Math.max(1, Math.min(64, this.count)))
         .name(Messages.raw("shop.amount.preview-name"), "item", name, "count", count)
         .lore(Messages.rawList(this.selling ? "shop.amount.preview-sell-lore" : "shop.amount.preview-buy-lore"),
            "price", price, "have", String.valueOf(this.held()), "balance", VaultHook.format(VaultHook.balance(this.viewer)))
         .build());

      this.set(18, ItemBuilder.of(Material.ARROW).name(Messages.raw("shop.amount.back")).build(), click -> this.parent.open());
      this.set(20, ItemBuilder.of(Material.PAPER)
         .name(Messages.raw("shop.amount.reset-name"))
         .lore(Messages.rawList("shop.amount.reset-lore"))
         .build(), click -> {
         this.count = this.minCount();
         this.refresh();
      });
      this.set(22, ItemBuilder.of(this.selling ? Material.GOLD_BLOCK : Material.EMERALD_BLOCK)
         .name(Messages.raw(this.selling ? "shop.amount.confirm-sell" : "shop.amount.confirm-buy"), "item", name, "count", count)
         .lore(Messages.rawList(this.selling ? "shop.amount.confirm-sell-lore" : "shop.amount.confirm-buy-lore"), "price", price)
         .glow(true)
         .build(), click -> this.confirm());
      this.set(24, ItemBuilder.of(Material.CHEST)
         .name(Messages.raw("shop.amount.max-name"))
         .lore(Messages.rawList(this.selling ? "shop.amount.max-sell-lore" : "shop.amount.max-buy-lore"))
         .build(), click -> {
         this.setMax();
         this.refresh();
      });
      if (this.selling ? this.item.buyable() : this.item.sellable()) {
         this.set(26, ItemBuilder.of(Material.HOPPER)
            .name(Messages.raw(this.selling ? "shop.amount.switch-to-buy" : "shop.amount.switch-to-sell"))
            .build(), click -> new AmountMenu(this.shop, this.viewer, this.item, this.parent, !this.selling).open());
      }
      this.fillEmpty(Gui.filler());
   }

   private ItemStack stepButton(Material icon, boolean add, int step) {
      return ItemBuilder.of(icon)
         .amount(Math.max(1, Math.min(64, step)))
         .name(Messages.raw(add ? "shop.amount.add" : "shop.amount.remove"), "step", String.valueOf(step))
         .build();
   }

   private void change(int by) {
      this.setCount(this.count + by);
      this.refresh();
   }

   /** Selling: everything carried. Buying: as many as the balance and free inventory space allow. */
   private void setMax() {
      if (this.selling) {
         this.count = Math.max(1, this.held());
         return;
      }
      int lots = this.maxCount() / this.step();
      if (this.item.buy() > 0.0) {
         lots = Math.min(lots, (int)Math.floor(VaultHook.balance(this.viewer) / this.item.buy()));
      }
      lots = Math.min(lots, this.freeSpace() / this.step());
      this.count = Math.max(1, lots) * this.step();
   }

   private void confirm() {
      if (this.selling) {
         this.shop.sellMaterial(this.viewer, this.item.material(), this.count);
         this.count = Math.max(1, Math.min(this.count, this.held()));
      } else {
         this.shop.buy(this.viewer, this.item, this.count / this.step());
      }
      this.refresh();
   }
}
