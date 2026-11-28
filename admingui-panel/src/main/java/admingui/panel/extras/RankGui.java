package admingui.panel.extras;

import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.gui.PagedMenu;
import admingui.panel.text.Messages;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Staff rank editor: pick a player (online from the list, or anyone with /ranks &lt;name&gt;), then a rank.
 *
 * Every click is checked again by {@link RankManager#assign}: OPs can give anyone any rank (themselves included);
 * other staff can't change their own rank, can only edit players ranked below them, and only hand out ranks below
 * their own.
 */
public final class RankGui {
   private static final Material[] ICONS = new Material[]{
      Material.NETHER_STAR, Material.NETHERITE_INGOT, Material.AMETHYST_SHARD, Material.DIAMOND, Material.EMERALD,
      Material.REDSTONE, Material.GOLD_INGOT, Material.IRON_INGOT, Material.BRICK, Material.PURPLE_DYE,
      Material.ORANGE_DYE, Material.LIGHT_BLUE_DYE, Material.YELLOW_DYE, Material.LIME_DYE, Material.GOLD_NUGGET,
      Material.RED_DYE, Material.PAPER
   };

   private RankGui() {
   }

   public static void openPlayerList(Player viewer, CombinedPlugin plugin) {
      if (checkOpen(viewer, plugin)) {
         new PlayersMenu(viewer, plugin).open();
      }
   }

   public static void openRanks(Player viewer, Player target, CombinedPlugin plugin) {
      openRanks(viewer, target.getUniqueId(), target.getName(), plugin);
   }

   /** The rank picker for any player, online or not. */
   public static void openRanks(Player viewer, UUID target, String targetName, CombinedPlugin plugin) {
      if (checkOpen(viewer, plugin)) {
         new RanksMenu(viewer, target, targetName, plugin, null).open();
      }
   }

   private static boolean checkOpen(Player viewer, CombinedPlugin plugin) {
      if (!viewer.isOp() && !viewer.hasPermission("adminpanel.ranks")) {
         Messages.send(viewer, "no-permission");
         return false;
      }
      if (!plugin.ranks().isEnabled()) {
         Messages.send(viewer, "ranks.disabled");
         return false;
      }
      return true;
   }

   private static final class PlayersMenu extends PagedMenu<Player> {
      private final CombinedPlugin plugin;

      private PlayersMenu(Player viewer, CombinedPlugin plugin) {
         super(viewer, 6, Messages.get(viewer, "ranks.menu.players-title"), null);
         this.plugin = plugin;
      }

      @Override
      protected List<Player> entries() {
         List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
         players.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
         return players;
      }

      @Override
      protected ItemStack icon(Player player) {
         RankManager ranks = this.plugin.ranks();
         String rank = ranks.getRank(player.getUniqueId());
         boolean editable = ranks.denyReason(this.viewer, player.getUniqueId(), rank, rank) == null;
         return ItemBuilder.of(Material.PLAYER_HEAD)
            .skull(player)
            .name(Messages.raw("ranks.menu.player-name"), "player", player.getName())
            .lore(Messages.raw("ranks.menu.current") + ranks.display(rank))
            .lore(editable ? Messages.raw("ranks.menu.click-edit") : Messages.raw("ranks.menu.cannot-edit"))
            .build();
      }

      @Override
      protected void onEntryClick(Player player, Click click) {
         new RanksMenu(this.viewer, player.getUniqueId(), player.getName(), this.plugin, this).open();
      }
   }

   private static final class RanksMenu extends PagedMenu<String> {
      private final UUID target;
      private final String targetName;
      private final CombinedPlugin plugin;
      private String current;
      private boolean saving;

      private RanksMenu(Player viewer, UUID target, String targetName, CombinedPlugin plugin, Menu parent) {
         super(viewer, 6, Messages.get(viewer, "ranks.menu.ranks-title", "player", targetName), parent);
         this.target = target;
         this.targetName = targetName;
         this.plugin = plugin;
         this.current = plugin.ranks().getRank(target);
         if (LuckPermsRanks.available() && Bukkit.getPlayer(target) == null) {
            // offline: read their real rank from LuckPerms storage, then redraw
            LuckPermsRanks.loadRank(target, plugin.ranks().hierarchy()).thenAccept(rank -> {
               if (rank != null) {
                  RankManager.runSync(() -> {
                     this.current = rank;
                     this.refreshIfOpen();
                  });
               }
            });
         }
      }

      private void refreshIfOpen() {
         if (this.viewer.isOnline() && this.viewer.getOpenInventory().getTopInventory().getHolder() == this) {
            this.refresh();
         }
      }

      @Override
      protected List<String> entries() {
         return this.plugin.ranks().hierarchy();
      }

      @Override
      protected ItemStack icon(String rank) {
         RankManager ranks = this.plugin.ranks();
         int index = ranks.hierarchy().indexOf(rank);
         boolean isCurrent = rank.equalsIgnoreCase(this.current);
         String deny = ranks.denyReason(this.viewer, this.target, this.current, rank);
         ItemBuilder builder = ItemBuilder.of(ICONS[Math.min(Math.max(index, 0), ICONS.length - 1)])
            .name(ranks.display(rank))
            .lore(Messages.rawList("ranks.menu.rank-lore"), "rank", rank, "position", String.valueOf(index + 1))
            .glow(isCurrent);
         if (isCurrent) {
            builder.lore(Messages.raw("ranks.menu.current-rank"));
         }
         String status;
         if (this.saving) {
            status = Messages.raw("ranks.menu.saving");
         } else if (deny == null) {
            status = Messages.raw("ranks.menu.click-set");
         } else if (deny.equals("ranks.self")) {
            status = Messages.raw("ranks.menu.own-rank");
         } else {
            status = Messages.raw("ranks.menu.too-high");
         }
         return builder.lore(status).build();
      }

      @Override
      protected void onEntryClick(String rank, Click click) {
         if (this.saving || rank.equalsIgnoreCase(this.current)) {
            return;
         }
         this.saving = true;
         this.refresh();
         // RankManager checks the editor's rights again against the target's rank as stored right now
         this.plugin.ranks().assign(this.viewer, this.target, this.targetName, rank, ok -> {
            this.saving = false;
            if (ok) {
               this.current = rank;
            }
            this.refreshIfOpen();
         });
      }
   }
}
