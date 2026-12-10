package admingui.panel.crates;

import admingui.panel.gui.ConfirmMenu;
import admingui.panel.gui.Gui;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.gui.PagedMenu;
import admingui.panel.hooks.VaultHook;
import admingui.panel.text.Messages;
import admingui.panel.text.Text;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** The player menus: crate list, reward preview, history, your keys, and buying keys. */
final class PlayerMenus {
   static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.ENGLISH).withZone(ZoneId.systemDefault());

   private PlayerMenus() {
   }

   static String mini(String text) {
      return Text.legacyToMini(text == null ? "" : text);
   }

   static String percent(double chance) {
      return String.format(Locale.ROOT, chance >= 1.0 ? "%.1f" : chance >= 0.01 ? "%.2f" : "%.4f", chance) + "%";
   }

   /** Opens {@code parent}, or closes the menu when there is none (a menu opened straight from a command). */
   static void back(Player viewer, Menu parent) {
      if (parent != null) {
         parent.open();
      } else {
         viewer.closeInventory();
      }
   }

   static ItemStack balanceIcon(Player viewer) {
      return ItemBuilder.of(Material.GOLD_INGOT).name(Messages.raw("shop.balance-name"), "balance", VaultHook.format(VaultHook.balance(viewer))).build();
   }

   // ---------------------------------------------------------------- /crates

   static final class CratesMenu extends PagedMenu<Crate> {
      private final CrateService service;

      CratesMenu(CrateService service, Player viewer, Menu parent) {
         super(viewer, rowsFor(service.crates.size()), Messages.get(viewer, "crates.menu-title"), parent);
         this.service = service;
      }

      @Override
      protected boolean tidy() {
         return true;
      }

      @Override
      protected List<Crate> entries() {
         List<Crate> list = new ArrayList<>(this.service.crates.values());
         list.sort((a, b) -> Boolean.compare(b.enabled, a.enabled));
         return list;
      }

      @Override
      protected ItemStack icon(Crate crate) {
         CrateKey key = this.service.key(crate.keyId);
         int keys = key == null ? 0 : this.service.totalKeys(this.viewer, key.id);
         ItemBuilder builder = ItemBuilder.of(crate.icon).modelData(crate.modelData).name(crate.name).lore(crate.description).lore("");
         builder.lore(Messages.raw("crates.list.key-line"), "!key", key == null ? "?" : mini(key.name), "keys", String.valueOf(keys));
         builder.lore(Messages.raw("crates.list.rewards-line"), "count", String.valueOf(crate.rewards.size()));
         String blocker = this.service.blocker(this.viewer, crate, false);
         if (!crate.enabled) {
            builder.lore(Messages.raw("crates.list.unavailable"));
         } else if ("crates.open-at-crate".equals(blocker)) {
            builder.lore(Messages.raw("crates.list.at-crate-only"));
         } else {
            builder.lore(Messages.raw("crates.list.available"));
         }
         builder.lore(Messages.rawList("crates.list.help"));
         return builder.glow(crate.enabled && keys > 0).build();
      }

      @Override
      protected void onEntryClick(Crate crate, Click click) {
         if (click.right()) {
            new PreviewMenu(this.service, this.viewer, crate, this).open();
         } else if (!this.service.open(this.viewer, crate, false)) {
            this.refresh();
         }
      }

      @Override
      protected void renderFooter() {
         this.set(this.footer(0), ItemBuilder.of(Material.BOOK).name(Messages.raw("crates.history-button")).build(),
            click -> new HistoryMenu(this.service, this.viewer, this.viewer.getUniqueId(), this.viewer.getName(), this).open());
         this.set(this.footer(1), ItemBuilder.of(Material.TRIPWIRE_HOOK).name(Messages.raw("crates.keys-button")).build(),
            click -> new KeysMenu(this.service, this.viewer, this).open());
         CrateData.PlayerData data = this.service.data.existing(this.viewer.getUniqueId());
         int unclaimed = data == null ? 0 : data.unclaimed.size();
         if (unclaimed > 0) {
            this.set(this.footer(2), ItemBuilder.of(Material.CHEST_MINECART).name(Messages.raw("crates.claim-button"), "amount", String.valueOf(unclaimed))
               .glow(true).build(), click -> {
               this.service.claim(this.viewer);
               this.refresh();
            });
         }
         if (this.service.shopEnabled) {
            this.set(this.footer(7), ItemBuilder.of(Material.EMERALD).name(Messages.raw("crates.shop.buy-name")).build(),
               click -> new BuyKeysMenu(this.service, this.viewer, this).open());
         }
         this.set(this.footer(8), balanceIcon(this.viewer));
      }
   }

   // ---------------------------------------------------------------- preview

   static final class PreviewMenu extends PagedMenu<CrateReward> {
      private final CrateService service;
      private final Crate crate;

      PreviewMenu(CrateService service, Player viewer, Crate crate, Menu parent) {
         super(viewer, 6, Messages.get(viewer, "crates.preview-title", "!crate", mini(crate.name)), parent);
         this.service = service;
         this.crate = crate;
      }

      @Override
      protected List<CrateReward> entries() {
         return this.crate.sortedRewards();
      }

      @Override
      protected ItemStack icon(CrateReward reward) {
         List<String> extra = new ArrayList<>();
         extra.add("");
         extra.add(Messages.raw("crates.preview.chance").replace("<chance>", percent(this.crate.chance(reward))));
         if (reward.oncePerPlayer) {
            CrateData.PlayerData data = this.service.data.existing(this.viewer.getUniqueId());
            boolean won = data != null && data.won.contains(this.crate.id + ":" + reward.id);
            extra.add(Messages.raw(won ? "crates.preview.already-won" : "crates.preview.once"));
         }
         return reward.icon(extra.toArray(new String[0]));
      }

      @Override
      protected void onEntryClick(CrateReward reward, Click click) {
      }

      @Override
      protected void renderFooter() {
         CrateKey key = this.service.key(this.crate.keyId);
         int keys = key == null ? 0 : this.service.totalKeys(this.viewer, key.id);
         this.set(this.footer(0), ItemBuilder.of(this.crate.icon).modelData(this.crate.modelData).name(this.crate.name).lore(this.crate.description)
            .lore("").lore(Messages.raw("crates.list.key-line"), "!key", key == null ? "?" : mini(key.name), "keys", String.valueOf(keys)).build());
         if (this.crate.enabled && this.service.openFromMenu && keys > 0) {
            this.set(this.footer(8), ItemBuilder.of(Material.LIME_CONCRETE).name(Messages.raw("crates.open-button")).glow(true).build(),
               click -> this.service.open(this.viewer, this.crate, false));
         }
      }
   }

   // ---------------------------------------------------------------- history

   static final class HistoryMenu extends PagedMenu<CrateData.History> {
      private final CrateService service;
      private final UUID target;

      HistoryMenu(CrateService service, Player viewer, UUID target, String name, Menu parent) {
         super(viewer, 6, Messages.get(viewer, "crates.history-title", "player", name == null ? "?" : name), parent);
         this.service = service;
         this.target = target;
      }

      @Override
      protected List<CrateData.History> entries() {
         CrateData.PlayerData data = this.service.data.existing(this.target);
         return data == null ? List.of() : new ArrayList<>(data.history);
      }

      @Override
      protected ItemStack icon(CrateData.History entry) {
         return ItemBuilder.of(entry.rarity().pane()).name(entry.rarity().color() + "<reward>", "reward", entry.rewardName())
            .lore(entry.rarity().tag())
            .lore(Messages.raw("crates.history.crate"), "crate", entry.crateName())
            .lore(Messages.raw("crates.history.time"), "time", DATE.format(Instant.ofEpochMilli(entry.time())))
            .build();
      }

      @Override
      protected void onEntryClick(CrateData.History entry, Click click) {
      }

      @Override
      protected void renderFooter() {
         CrateData.PlayerData data = this.service.data.existing(this.target);
         this.set(this.footer(0), ItemBuilder.of(Material.KNOWLEDGE_BOOK).name(Messages.raw("crates.history.total"),
            "opened", String.valueOf(data == null ? 0 : data.opened)).build());
      }
   }

   // ---------------------------------------------------------------- stored keys

   static final class KeysMenu extends PagedMenu<CrateKey> {
      private final CrateService service;

      KeysMenu(CrateService service, Player viewer, Menu parent) {
         super(viewer, rowsFor(service.keys.size()), Messages.get(viewer, "crates.keys-title"), parent);
         this.service = service;
      }

      @Override
      protected boolean tidy() {
         return true;
      }

      @Override
      protected List<CrateKey> entries() {
         return new ArrayList<>(this.service.keys.values());
      }

      @Override
      protected ItemStack icon(CrateKey key) {
         int carried = this.service.carriedKeys(this.viewer, key.id);
         int stored = this.service.storedKeys(this.viewer.getUniqueId(), key.id);
         return ItemBuilder.of(this.service.keyItem(key, 1)).amount(Math.max(1, Math.min(64, carried + stored)))
            .lore(Messages.rawList("crates.keys.lore"), "carried", String.valueOf(carried), "stored", String.valueOf(stored)).build();
      }

      @Override
      protected void onEntryClick(CrateKey key, Click click) {
         // left: virtual -> physical, right: physical -> virtual; shift moves them all
         int amount = click.shift() ? Integer.MAX_VALUE : 1;
         if (click.right()) {
            this.service.depositKeys(this.viewer, key, amount);
         } else {
            this.service.withdrawKeys(this.viewer, key, amount);
         }
         this.refresh();
      }

      @Override
      protected void renderFooter() {
         CrateData.PlayerData data = this.service.data.existing(this.viewer.getUniqueId());
         int unclaimed = data == null ? 0 : data.unclaimed.size();
         if (unclaimed > 0) {
            this.set(this.footer(0), ItemBuilder.of(Material.CHEST_MINECART).name(Messages.raw("crates.claim-button"), "amount", String.valueOf(unclaimed))
               .glow(true).build(), click -> {
               this.service.claim(this.viewer);
               this.refresh();
            });
         }
         this.set(this.footer(7), ItemBuilder.of(Material.ENDER_EYE).name(Messages.raw("crates.keys.deposit-all-name"))
            .lore(Messages.rawList("crates.keys.deposit-all-lore")).build(), click -> {
            this.service.depositKeys(this.viewer, null, Integer.MAX_VALUE);
            this.refresh();
         });
      }
   }

   // ---------------------------------------------------------------- buy keys

   static final class BuyKeysMenu extends PagedMenu<CrateKey> {
      private final CrateService service;

      BuyKeysMenu(CrateService service, Player viewer, Menu parent) {
         super(viewer, rowsFor((int) service.keys.values().stream().filter(CrateKey::buyable).count()), Messages.get(viewer, "crates.buy-title"), parent);
         this.service = service;
      }

      @Override
      protected boolean tidy() {
         return true;
      }

      @Override
      protected List<CrateKey> entries() {
         return this.service.keys.values().stream().filter(CrateKey::buyable).toList();
      }

      @Override
      protected ItemStack icon(CrateKey key) {
         ItemBuilder builder = ItemBuilder.of(this.service.keyItem(key, 1)).lore("");
         for (CrateKey.Bundle offer : key.offers()) {
            builder.lore(Messages.raw("crates.buy.offer-line"), "amount", String.valueOf(offer.amount()), "price", CrateService.money(offer.price()));
         }
         return builder.lore(Messages.rawList("crates.buy.help")).build();
      }

      @Override
      protected void onEntryClick(CrateKey key, Click click) {
         new BuyOffersMenu(this.service, this.viewer, key, this).open();
      }

      @Override
      protected void renderFooter() {
         this.set(this.footer(8), balanceIcon(this.viewer));
      }
   }

   /**
    * Single key and bundles for one key type, plus a switch for how the keys arrive (virtual or physical). Every
    * purchase goes through a confirm screen.
    */
   static final class BuyOffersMenu extends Menu {
      private static final int[] SLOTS = {10, 11, 12, 13, 14, 15, 16};
      private final CrateService service;
      private final CrateKey key;
      private final Menu parent;
      private boolean physical;

      BuyOffersMenu(CrateService service, Player viewer, CrateKey key, Menu parent) {
         super(viewer, 3, Messages.get(viewer, "crates.buy-offers-title", "!key", mini(key.name)));
         this.service = service;
         this.key = key;
         this.parent = parent;
      }

      @Override
      protected void render() {
         this.set(26, balanceIcon(this.viewer));
         List<CrateKey.Bundle> offers = this.key.offers();
         int skip = Math.max(0, (SLOTS.length - offers.size()) / 2);
         for (int i = 0; i < offers.size() && i + skip < SLOTS.length; i++) {
            CrateKey.Bundle offer = offers.get(i);
            ItemStack icon = this.offerIcon(offer);
            boolean physical = this.physical;
            this.set(SLOTS[i + skip], icon, click -> ConfirmMenu.open(this.viewer, icon, () -> {
               this.service.buy(this.viewer, this.key, offer, physical);
               this.open();
            }, this::open));
         }
         this.set(4, ItemBuilder.of(this.physical ? Material.TRIPWIRE_HOOK : Material.ENDER_EYE)
            .name(Messages.raw(this.physical ? "crates.buy.mode-physical" : "crates.buy.mode-virtual"))
            .lore(Messages.rawList(this.physical ? "crates.buy.mode-physical-lore" : "crates.buy.mode-virtual-lore"))
            .lore(Messages.raw("crates.buy.mode-switch")).glow(true).build(), click -> {
            this.physical = !this.physical;
            this.refresh();
         });
         this.set(22, Gui.back(), click -> back(this.viewer, this.parent));
         this.fillEmpty(Gui.filler());
      }

      private ItemStack offerIcon(CrateKey.Bundle offer) {
         return ItemBuilder.of(this.service.keyItem(this.key, 1)).amount(Math.min(64, offer.amount()))
            .name(Messages.raw("crates.buy.offer-name"), "amount", String.valueOf(offer.amount()), "!key", mini(this.key.name))
            .lore(Messages.rawList("crates.buy.offer-lore"), "price", CrateService.money(offer.price()),
               "each", CrateService.money(offer.price() / offer.amount()), "balance", VaultHook.format(VaultHook.balance(this.viewer)))
            .lore(Messages.raw(this.physical ? "crates.buy.delivered-physical" : "crates.buy.delivered-virtual"))
            .build();
      }
   }
}
