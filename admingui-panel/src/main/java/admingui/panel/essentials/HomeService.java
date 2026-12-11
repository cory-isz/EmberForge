package admingui.panel.essentials;

import admingui.panel.gui.ConfirmMenu;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.PagedMenu;
import admingui.panel.text.Messages;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Player homes: {@code /sethome [name]}, {@code /home [name]}, {@code /delhome <name>} and the {@code /homes} menu.
 * How many homes a player may have comes from {@code homes.limits} in config.yml; staff with
 * {@code adminpanel.homes.others} can use and delete other players' homes as {@code player:home}.
 */
public final class HomeService {
   public static final String DEFAULT_NAME = "home";
   private static final Pattern NAME = Pattern.compile("[a-z0-9_-]{1,16}");

   private final JavaPlugin plugin;
   private final EssentialsData data;
   private final Warmup warmup;

   public HomeService(JavaPlugin plugin, EssentialsData data, Warmup warmup) {
      this.plugin = plugin;
      this.data = data;
      this.warmup = warmup;
   }

   public static boolean validName(String name) {
      return name != null && NAME.matcher(name.toLowerCase(Locale.ROOT)).matches();
   }

   /** Most homes {@code player} may have: the highest {@code homes.limits} tier they have, or unlimited. */
   public int limit(Player player) {
      if (player.hasPermission("adminpanel.homes.unlimited")) {
         return Integer.MAX_VALUE;
      }
      ConfigurationSection limits = this.plugin.getConfig().getConfigurationSection("homes.limits");
      int best = limits == null ? 3 : Math.max(0, limits.getInt("default", 3));
      if (limits != null) {
         for (String tier : limits.getKeys(false)) {
            if (!tier.equalsIgnoreCase("default") && player.hasPermission("adminpanel.homes.limit." + tier.toLowerCase(Locale.ROOT))) {
               best = Math.max(best, limits.getInt(tier));
            }
         }
      }
      return best;
   }

   public List<String> homes(UUID owner) {
      return this.data.homes(owner);
   }

   private static String limitText(int limit) {
      return limit == Integer.MAX_VALUE ? "∞" : String.valueOf(limit);
   }

   /** Sets (or moves) one of the player's own homes where they stand. */
   public boolean set(Player player, String rawName) {
      String name = rawName == null ? DEFAULT_NAME : rawName.toLowerCase(Locale.ROOT);
      if (!validName(name)) {
         Messages.send(player, "homes.bad-name");
         return false;
      }
      List<String> blocked = this.plugin.getConfig().getStringList("homes.disabled-worlds");
      if (blocked.stream().anyMatch(world -> world.equalsIgnoreCase(player.getWorld().getName()))) {
         Messages.send(player, "homes.world-disabled");
         return false;
      }
      UUID id = player.getUniqueId();
      boolean moving = this.data.hasHome(id, name);
      int limit = this.limit(player);
      if (!moving && this.data.homes(id).size() >= limit) {
         Messages.send(player, "homes.limit", "limit", limitText(limit));
         return false;
      }
      this.data.setHome(id, player.getName(), name, player.getLocation());
      Messages.send(player, moving ? "homes.moved" : "homes.set", "home", name);
      return true;
   }

   /** Deletes a home of {@code owner}. {@code by} is told what happened. */
   public boolean delete(Player by, UUID owner, String name) {
      if (!this.data.deleteHome(owner, name)) {
         Messages.send(by, "homes.not-found", "home", name.toLowerCase(Locale.ROOT));
         return false;
      }
      Messages.send(by, "homes.deleted", "home", name.toLowerCase(Locale.ROOT));
      return true;
   }

   /** Teleports {@code player} to a home of {@code owner}, after the warmup. */
   public void go(Player player, UUID owner, String name) {
      String home = name.toLowerCase(Locale.ROOT);
      Location location = this.data.home(owner, home);
      if (location == null) {
         if (this.data.hasHome(owner, home)) {
            Messages.send(player, "homes.world-missing", "home", home, "world", this.data.homeWorld(owner, home));
         } else {
            Messages.send(player, "homes.not-found", "home", home);
         }
         return;
      }
      this.warmup.teleport(player, location, home, "homes.teleported");
   }

   /** {@code /home} with no name: the only home, else the one called "home", else the menu. */
   public void goDefault(Player player) {
      List<String> homes = this.data.homes(player.getUniqueId());
      if (homes.isEmpty()) {
         Messages.send(player, "homes.none");
      } else if (homes.size() == 1) {
         this.go(player, player.getUniqueId(), homes.get(0));
      } else if (homes.contains(DEFAULT_NAME)) {
         this.go(player, player.getUniqueId(), DEFAULT_NAME);
      } else {
         this.openMenu(player, player.getUniqueId(), player.getName());
      }
   }

   /** The first free name of "home", "home2", "home3"... */
   public String nextFreeName(UUID owner) {
      if (!this.data.hasHome(owner, DEFAULT_NAME)) {
         return DEFAULT_NAME;
      }
      for (int n = 2; ; n++) {
         if (!this.data.hasHome(owner, DEFAULT_NAME + n)) {
            return DEFAULT_NAME + n;
         }
      }
   }

   /** A player's UUID by name: online players first, then anyone who has set a home. */
   public UUID findOwner(String name) {
      Player online = org.bukkit.Bukkit.getPlayerExact(name);
      return online != null ? online.getUniqueId() : this.data.findByName(name);
   }

   public String ownerName(UUID owner, String fallback) {
      String stored = this.data.storedName(owner);
      return stored == null ? fallback : stored;
   }

   public void openMenu(Player viewer, UUID owner, String ownerName) {
      new HomesMenu(viewer, owner, ownerName).open();
   }

   /** A player's homes. Click to teleport, shift-click to delete, and a button to set a home where you stand. */
   private final class HomesMenu extends PagedMenu<String> {
      private final UUID owner;
      private final String ownerName;

      private HomesMenu(Player viewer, UUID owner, String ownerName) {
         super(viewer, PagedMenu.rowsFor(HomeService.this.data.homes(owner).size()),
            Messages.get(viewer, "homes.menu.title", "player", ownerName), null);
         this.owner = owner;
         this.ownerName = ownerName;
      }

      private boolean own() {
         return this.owner.equals(this.viewer.getUniqueId());
      }

      @Override
      protected boolean tidy() {
         return true;
      }

      @Override
      protected List<String> entries() {
         return HomeService.this.data.homes(this.owner);
      }

      @Override
      protected ItemStack icon(String home) {
         Location location = HomeService.this.data.home(this.owner, home);
         if (location == null) {
            return ItemBuilder.of(Material.GRAY_BED).viewer(this.viewer)
               .name(Messages.raw("homes.menu.icon-name"), "home", home)
               .lore(Messages.rawList("homes.menu.missing-lore"), "world", HomeService.this.data.homeWorld(this.owner, home))
               .build();
         }
         return ItemBuilder.of(Material.RED_BED).viewer(this.viewer)
            .name(Messages.raw("homes.menu.icon-name"), "home", home)
            .lore(Messages.rawList("homes.menu.icon-lore"), "world", location.getWorld().getName(),
               "x", String.valueOf(location.getBlockX()), "y", String.valueOf(location.getBlockY()), "z", String.valueOf(location.getBlockZ()))
            .build();
      }

      @Override
      protected void onEntryClick(String home, Click click) {
         if (click.shift()) {
            ConfirmMenu.open(this.viewer, this.icon(home), () -> {
               HomeService.this.delete(this.viewer, this.owner, home);
               new HomesMenu(this.viewer, this.owner, this.ownerName).open();
            }, this::open);
         } else {
            this.close();
            HomeService.this.go(this.viewer, this.owner, home);
         }
      }

      @Override
      protected void renderFooter() {
         int count = HomeService.this.data.homes(this.owner).size();
         if (this.own()) {
            int limit = HomeService.this.limit(this.viewer);
            this.set(this.footer(0), ItemBuilder.of(Material.LIME_BED).viewer(this.viewer)
               .name(Messages.raw("homes.menu.set-here"))
               .lore(Messages.rawList("homes.menu.set-here-lore"), "count", String.valueOf(count), "limit", limitText(limit))
               .build(), click -> {
               if (HomeService.this.set(this.viewer, HomeService.this.nextFreeName(this.owner))) {
                  new HomesMenu(this.viewer, this.owner, this.ownerName).open();
               }
            });
         }
      }
   }
}
