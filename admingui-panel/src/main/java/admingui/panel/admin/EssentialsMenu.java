package admingui.panel.admin;

import admingui.panel.essentials.EssentialsModule;
import admingui.panel.essentials.Features;
import admingui.panel.gui.ConfirmMenu;
import admingui.panel.gui.Gui;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.gui.PagedMenu;
import admingui.panel.suite.SuiteBootstrap;
import admingui.panel.text.Messages;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import io.papermc.paper.ban.BanListType;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.ban.ProfileBanList;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.profile.PlayerProfile;

/**
 * Server Features page of the admin panel: turn each feature (homes, spawn, warps, moderation...) on or off,
 * set spawn, vanish, staff chat, and the lists of banned and muted players.
 */
public final class EssentialsMenu extends Menu {
   private static final int[] MODULE_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21};

   public EssentialsMenu(Player viewer) {
      super(viewer, 5, Messages.get(viewer, "tools.menu.features"));
   }

   @Override
   protected void render() {
      Player p = this.viewer;
      this.set(4, ItemBuilder.of(Material.LODESTONE).name("&b&lServer Features")
         .lore("&7Turn features on or off.").lore("&7A turned-off command goes to another").lore("&7plugin that has it, if there is one.").build());

      if (Tools.can(p, "essentials")) {
         Features.Module[] modules = Features.Module.values();
         for (int i = 0; i < modules.length && i < MODULE_SLOTS.length; i++) {
            Features.Module module = modules[i];
            boolean on = Features.enabled(module);
            this.set(MODULE_SLOTS[i], ItemBuilder.of(on ? Material.LIME_DYE : Material.GRAY_DYE)
               .name((on ? "&a" : "&7") + module.title())
               .lore(module.commands().isEmpty() ? "&7No commands" : "&7/" + String.join(", /", module.commands()))
               .lore("&7Status: " + (on ? "&aON" : "&cOFF"))
               .lore(on ? "&eClick to turn off" : "&eClick to turn on").build(), c -> {
               Features.set(module, !on);
               EssentialsModule module0 = EssentialsModule.get();
               if (module0 != null) {
                  module0.reload();
               }
               Tools.ok(p, module.title() + (on ? " turned off." : " turned on."));
               this.refresh();
            });
         }
      }

      EssentialsModule essentials = EssentialsModule.get();
      if (essentials != null && p.hasPermission("adminpanel.spawn.set")) {
         this.set(23, ItemBuilder.of(Material.RESPAWN_ANCHOR).name("&a&lSet Spawn Here").lore("&7Where /spawn takes players").build(),
            c -> ConfirmMenu.open(p, ItemBuilder.of(Material.RESPAWN_ANCHOR).name("&aSet spawn where you stand?").build(), () -> {
               essentials.spawn().setSpawn(p);
               this.open();
            }, this::open));
      }
      if (essentials != null && p.hasPermission("adminpanel.vanish") && Features.enabled(Features.Module.VANISH)) {
         boolean vanished = essentials.vanish().isVanished(p);
         this.set(24, ItemBuilder.of(vanished ? Material.ENDER_EYE : Material.ENDER_PEARL).name("&d&lVanish")
            .lore("&7Status: " + (vanished ? "&aON" : "&cOFF")).lore("&eClick to toggle").build(), c -> {
            essentials.vanish().toggle(p);
            this.refresh();
         });
      }
      var staff = SuiteBootstrap.staff();
      if (staff != null && staff.canStaffChat(p) && Features.enabled(Features.Module.STAFFCHAT)) {
         boolean on = staff.inStaffChat(p);
         this.set(25, ItemBuilder.of(Material.WRITABLE_BOOK).name("&b&lStaff Chat")
            .lore("&7Your chat goes to staff only").lore("&7Status: " + (on ? "&aON" : "&cOFF")).lore("&eClick to toggle").build(), c -> {
            staff.toggleStaffChat(p);
            this.refresh();
         });
      }
      if (Tools.can(p, "ban")) {
         this.set(30, ItemBuilder.of(Material.BARRIER).name("&c&lBanned Players").lore("&eClick to see and unban").build(),
            c -> new BannedMenu(p, this).open());
      }
      if (Tools.can(p, "mute")) {
         this.set(32, ItemBuilder.of(Material.PAPER).name("&6&lMuted Players").lore("&eClick to see and unmute").build(),
            c -> new MutedMenu(p, this).open());
      }

      this.set(40, Gui.back(), c -> new AdminMenu(p).open());
      this.fillEmpty(Gui.filler());
   }

   private static String format(java.util.Date date) {
      return date == null ? "never" : new SimpleDateFormat("yyyy-MM-dd HH:mm").format(date);
   }

   /** Banned players; click one to unban. */
   private static final class BannedMenu extends PagedMenu<PlayerProfile> {
      private BannedMenu(Player viewer, Menu parent) {
         super(viewer, 6, Messages.get(viewer, "tools.menu.banned"), parent);
      }

      private static ProfileBanList bans() {
         return Bukkit.getBanList(BanListType.PROFILE);
      }

      @Override
      protected List<PlayerProfile> entries() {
         List<PlayerProfile> out = new ArrayList<>();
         for (Object raw : bans().getEntries()) {
            if (raw instanceof org.bukkit.BanEntry<?> entry && entry.getBanTarget() instanceof PlayerProfile profile) {
               out.add(profile);
            }
         }
         out.sort(Comparator.comparing(profile -> String.valueOf(profile.getName()).toLowerCase(java.util.Locale.ROOT)));
         return out;
      }

      @Override
      protected ItemStack icon(PlayerProfile profile) {
         var entry = bans().getBanEntry(profile);
         ItemBuilder icon = ItemBuilder.of(Material.PLAYER_HEAD).name("&c" + (profile.getName() == null ? "Unknown" : profile.getName()));
         if (entry != null) {
            icon.lore("&7Reason: &f<reason>", "reason", entry.getReason() == null ? "none" : entry.getReason())
               .lore("&7By: &f<source>", "source", String.valueOf(entry.getSource()))
               .lore("&7Ends: &f" + format(entry.getExpiration()));
         }
         return icon.lore("&eClick to unban").build();
      }

      @Override
      protected void onEntryClick(PlayerProfile profile, Click click) {
         String name = profile.getName() == null ? "that player" : profile.getName();
         ConfirmMenu.open(this.viewer, ItemBuilder.of(Material.LIME_DYE).name("&aUnban " + name + "?").build(), () -> {
            bans().pardon(profile);
            Tools.history(profile.getName(), "UNBAN by " + this.viewer.getName());
            Tools.ok(this.viewer, name + " was unbanned.");
            this.open();
         }, this::open);
      }
   }

   /** Muted players; click one to unmute. */
   private static final class MutedMenu extends PagedMenu<UUID> {
      private MutedMenu(Player viewer, Menu parent) {
         super(viewer, 6, Messages.get(viewer, "tools.menu.muted"), parent);
      }

      @Override
      protected List<UUID> entries() {
         Map<UUID, Long> mutes = Tools.mutes();
         List<UUID> out = new ArrayList<>(mutes.keySet());
         out.sort(Comparator.comparing(id -> String.valueOf(Bukkit.getOfflinePlayer(id).getName()).toLowerCase(java.util.Locale.ROOT)));
         return out;
      }

      @Override
      protected ItemStack icon(UUID id) {
         OfflinePlayer t = Bukkit.getOfflinePlayer(id);
         long left = Tools.muteMinutesLeft(id);
         return ItemBuilder.of(Material.PLAYER_HEAD).name("&6" + (t.getName() == null ? id.toString().substring(0, 8) : t.getName()))
            .lore("&7Left: &f" + (left < 0 ? "until unmuted" : Tools.describe(java.time.Duration.ofMinutes(left))))
            .lore("&eClick to unmute").build();
      }

      @Override
      protected void onEntryClick(UUID id, Click click) {
         Tools.applyUnmute(this.viewer, Bukkit.getOfflinePlayer(id));
         this.refresh();
      }
   }
}
