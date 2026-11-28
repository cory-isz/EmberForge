package admingui.panel.suite;

import admingui.panel.extras.LocationsStore;
import admingui.panel.gui.ConfirmMenu;
import admingui.panel.gui.Gui;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.gui.PagedMenu;
import admingui.panel.text.Messages;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * The one kit system. {@code /kit} and {@code /skit} both use it.
 *
 * A kit stores the 36 main inventory slots, the 4 armor slots and the offhand separately, plus a cooldown and an
 * optional permission. Kits saved by older versions (whole inventory in {@code items}) still claim correctly.
 */
public class KitService {
   private static final int STORAGE_SLOTS = 36;
   private final JavaPlugin plugin;
   private final SuiteData data;

   public KitService(JavaPlugin var1, SuiteData var2) {
      this.plugin = var1;
      this.data = var2;
   }

   public static boolean isAdmin(Player player) {
      return player.isOp() || player.hasPermission("adminpanel.kits.admin") || player.hasPermission("adminpanel.admin");
   }

   public void create(Player player, String name, long cooldownSeconds) {
      this.create(player, name, cooldownSeconds, "");
   }

   public void create(Player player, String name, long cooldownSeconds, String permission) {
      if (!isAdmin(player)) {
         Messages.send(player, "no-permission");
         return;
      }

      String id = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "");
      if (id.isEmpty()) {
         Messages.send(player, "kits.usage-create");
         return;
      }

      PlayerInventory inventory = player.getInventory();
      this.data.saveKit(id, inventory.getStorageContents(), inventory.getArmorContents(), Math.max(0L, cooldownSeconds));
      this.data.setKitOffhand(id, isEmpty(inventory.getItemInOffHand()) ? null : inventory.getItemInOffHand().clone());
      this.data.setKitPermission(id, permission);
      Messages.send(player, "kits.created", "kit", id, "cooldown", formatSeconds(cooldownSeconds),
         "permission", permission == null || permission.isEmpty() ? Messages.raw("kits.everyone") : permission);
   }

   public void delete(Player player, String name) {
      if (!isAdmin(player)) {
         Messages.send(player, "no-permission");
         return;
      }
      if (!this.data.hasKit(name)) {
         Messages.send(player, "kits.not-found", "kit", name);
         return;
      }
      this.data.deleteKit(name);
      Messages.send(player, "kits.deleted", "kit", name.toLowerCase(Locale.ROOT));
   }

   public boolean canUse(Player player, String kit) {
      String permission = this.data.kitPermission(kit);
      return permission.isEmpty() || player.hasPermission(permission) || isAdmin(player);
   }

   /** Milliseconds until {@code player} can claim {@code kit} again, or 0. */
   public long cooldownLeft(Player player, String kit) {
      if (player.isOp() || player.hasPermission("adminpanel.kits.bypass")) {
         return 0L;
      }
      long cooldown = this.data.kitCd(kit) * 1000L;
      long elapsed = System.currentTimeMillis() - this.data.lastClaim(player.getUniqueId(), kit);
      return cooldown > 0L && elapsed < cooldown ? cooldown - elapsed : 0L;
   }

   public void claim(Player player, String name) {
      String kit = name.toLowerCase(Locale.ROOT);
      ItemStack[] stored = this.data.kitItems(kit);
      if (stored == null) {
         Messages.send(player, "kits.not-found", "kit", kit);
         return;
      }
      if (!this.canUse(player, kit)) {
         Messages.send(player, "kits.locked", "kit", kit);
         return;
      }
      long left = this.cooldownLeft(player, kit);
      if (left > 0L) {
         Messages.send(player, "kits.cooldown", "kit", kit, "time", formatSeconds(left / 1000L + 1L));
         return;
      }

      Contents contents = this.contents(kit, stored);
      PlayerInventory inventory = player.getInventory();
      List<ItemStack> overflow = new ArrayList<>();

      for (ItemStack item : contents.storage()) {
         if (!isEmpty(item)) {
            overflow.addAll(inventory.addItem(item.clone()).values());
         }
      }

      ItemStack[] armor = inventory.getArmorContents();
      for (int slot = 0; slot < Math.min(4, contents.armor().length); slot++) {
         ItemStack piece = contents.armor()[slot];
         if (isEmpty(piece)) {
            continue;
         }
         if (isEmpty(armor[slot])) {
            armor[slot] = piece.clone();
         } else {
            overflow.addAll(inventory.addItem(piece.clone()).values());
         }
      }
      inventory.setArmorContents(armor);

      if (!isEmpty(contents.offhand())) {
         if (isEmpty(inventory.getItemInOffHand())) {
            inventory.setItemInOffHand(contents.offhand().clone());
         } else {
            overflow.addAll(inventory.addItem(contents.offhand().clone()).values());
         }
      }

      for (ItemStack item : overflow) {
         player.getWorld().dropItemNaturally(player.getLocation(), item);
      }

      this.data.setClaim(player.getUniqueId(), kit, System.currentTimeMillis());
      Messages.send(player, overflow.isEmpty() ? "kits.claimed" : "kits.claimed-dropped", "kit", kit);
   }

   private record Contents(ItemStack[] storage, ItemStack[] armor, ItemStack offhand) {
   }

   /** Reads a kit, splitting old whole-inventory saves (36 storage + 4 armor + offhand) into the right parts. */
   private Contents contents(String kit, ItemStack[] stored) {
      ItemStack[] armor = this.data.kitArmor(kit);
      ItemStack offhand = this.data.kitOffhand(kit);
      if (stored.length <= STORAGE_SLOTS) {
         return new Contents(stored, armor, offhand);
      }

      ItemStack[] storage = Arrays.copyOf(stored, STORAGE_SLOTS);
      boolean hasSavedArmor = Arrays.stream(armor).anyMatch(item -> !isEmpty(item));
      if (!hasSavedArmor) {
         armor = Arrays.copyOfRange(stored, STORAGE_SLOTS, Math.min(stored.length, STORAGE_SLOTS + 4));
      }
      if (offhand == null && stored.length > STORAGE_SLOTS + 4) {
         offhand = stored[STORAGE_SLOTS + 4];
      }
      return new Contents(storage, armor, offhand);
   }

   /** Moves kits from the old /kit system (locations-homes-kits.yml) in, once. Old data stays as a backup. */
   public void migrateFrom(LocationsStore legacy) {
      if (legacy == null || legacy.kitsMigrated()) {
         return;
      }

      int moved = 0;
      for (String name : legacy.listKits()) {
         ItemStack[] items = legacy.getKitItems(name);
         if (items == null) {
            continue;
         }
         String id = this.data.hasKit(name) ? name + "_old" : name;
         this.data.saveKit(id, items, new ItemStack[4], legacy.getKitCooldown(name));
         for (Map.Entry<String, Long> claim : legacy.legacyKitClaims(name).entrySet()) {
            try {
               this.data.setClaim(UUID.fromString(claim.getKey()), id, claim.getValue());
            } catch (IllegalArgumentException ignored) {
            }
         }
         moved++;
      }

      legacy.markKitsMigrated();
      if (moved > 0) {
         this.plugin.getLogger().info("Moved " + moved + " kit(s) from the old /kit system into the unified kit system.");
      }
   }

   public void openGui(Player player) {
      new KitsMenu(player, null).open();
   }

   public void openGui(Player player, Menu parent) {
      new KitsMenu(player, parent).open();
   }

   private static boolean isEmpty(ItemStack item) {
      return item == null || item.getType().isAir();
   }

   static String formatSeconds(long seconds) {
      if (seconds <= 0L) {
         return Messages.raw("kits.no-cooldown");
      }
      long days = seconds / 86400L;
      long hours = seconds % 86400L / 3600L;
      long minutes = seconds % 3600L / 60L;
      long secs = seconds % 60L;
      StringBuilder out = new StringBuilder();
      if (days > 0L) {
         out.append(days).append("d ");
      }
      if (hours > 0L) {
         out.append(hours).append("h ");
      }
      if (minutes > 0L) {
         out.append(minutes).append("m ");
      }
      if (secs > 0L || out.length() == 0) {
         out.append(secs).append("s");
      }
      return out.toString().trim();
   }

   /** Kit list. Left-click claims, right-click previews, admins shift-click to delete. */
   private final class KitsMenu extends PagedMenu<String> {
      private final boolean admin;

      private KitsMenu(Player viewer, Menu parent) {
         super(viewer, 6, Messages.get(viewer, isAdmin(viewer) ? "kits.menu.admin-title" : "kits.menu.title"), parent);
         this.admin = isAdmin(viewer);
      }

      @Override
      protected List<String> entries() {
         return KitService.this.data.listKits().stream()
            .filter(kit -> this.admin || !KitService.this.plugin.getConfig().getBoolean("kits.hide-locked", false) || KitService.this.canUse(this.viewer, kit))
            .sorted()
            .toList();
      }

      @Override
      protected ItemStack icon(String kit) {
         ItemStack[] items = KitService.this.data.kitItems(kit);
         Material material = Material.CHEST;
         if (items != null) {
            for (ItemStack item : items) {
               if (!isEmpty(item)) {
                  material = item.getType();
                  break;
               }
            }
         }

         long left = KitService.this.cooldownLeft(this.viewer, kit);
         String status;
         if (!KitService.this.canUse(this.viewer, kit)) {
            status = Messages.raw("kits.menu.status-locked");
         } else if (left > 0L) {
            status = Messages.raw("kits.menu.status-cooldown").replace("<time>", formatSeconds(left / 1000L + 1L));
         } else {
            status = Messages.raw("kits.menu.status-ready");
         }

         ItemBuilder builder = ItemBuilder.of(material)
            .name(Messages.raw("kits.menu.icon-name"), "kit", kit)
            .lore(Messages.rawList("kits.menu.icon-lore"), "kit", kit, "cooldown", formatSeconds(KitService.this.data.kitCd(kit)))
            .lore(status)
            .glow(left == 0L && KitService.this.canUse(this.viewer, kit));
         if (this.admin) {
            String permission = KitService.this.data.kitPermission(kit);
            builder.lore(Messages.rawList("kits.menu.admin-lore"), "permission", permission.isEmpty() ? Messages.raw("kits.everyone") : permission);
         }
         return builder.build();
      }

      @Override
      protected void onEntryClick(String kit, Click click) {
         if (this.admin && click.shift()) {
            ConfirmMenu.open(this.viewer, this.icon(kit), () -> {
               KitService.this.delete(this.viewer, kit);
               new KitsMenu(this.viewer, null).open();
            }, this::open);
         } else if (click.right()) {
            new PreviewMenu(this.viewer, kit, this).open();
         } else {
            KitService.this.claim(this.viewer, kit);
            this.refresh();
         }
      }

      @Override
      protected void renderFooter() {
         if (this.admin) {
            this.set(this.footer(0), ItemBuilder.of(Material.BOOK)
               .name(Messages.raw("kits.menu.help-name"))
               .lore(Messages.rawList("kits.menu.help-lore"))
               .build());
         }
      }
   }

   /** Read-only view of what a kit contains. */
   private final class PreviewMenu extends Menu {
      private final String kit;
      private final Menu parent;

      private PreviewMenu(Player viewer, String kit, Menu parent) {
         super(viewer, 6, Messages.get(viewer, "kits.menu.preview-title", "kit", kit));
         this.kit = kit;
         this.parent = parent;
      }

      @Override
      protected void render() {
         ItemStack[] stored = KitService.this.data.kitItems(this.kit);
         if (stored == null) {
            return;
         }
         Contents contents = KitService.this.contents(this.kit, stored);
         for (int i = 0; i < Math.min(STORAGE_SLOTS, contents.storage().length); i++) {
            if (!isEmpty(contents.storage()[i])) {
               this.set(i, contents.storage()[i].clone());
            }
         }
         // armor (helmet first) and offhand along the bottom row
         ItemStack[] armor = contents.armor();
         for (int i = 0; i < Math.min(4, armor.length); i++) {
            if (!isEmpty(armor[i])) {
               this.set(48 - i, armor[i].clone());
            }
         }
         if (!isEmpty(contents.offhand())) {
            this.set(50, contents.offhand().clone());
         }
         this.set(53, Gui.back(), click -> this.parent.open());
         this.set(52, ItemBuilder.of(Material.LIME_DYE).name(Messages.raw("kits.menu.claim-button")).build(), click -> {
            KitService.this.claim(this.viewer, this.kit);
            this.parent.open();
         });
         for (int slot = 36; slot < 54; slot++) {
            this.fillSlots(List.of(slot), Gui.filler());
         }
      }
   }
}
