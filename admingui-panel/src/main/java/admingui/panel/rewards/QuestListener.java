package admingui.panel.rewards;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.FurnaceExtractEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/** Turns game events into quest progress. */
public final class QuestListener implements Listener {
   private static final int PLACED_MEMORY = 100_000;
   private static final long AFK_MILLIS = 5L * 60L * 1000L;

   private final QuestService quests;
   /** Blocks players placed recently, so place-then-break farming doesn't count as mining. */
   private final Map<String, Boolean> placed = new LinkedHashMap<>(16, 0.75F, false) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
         return this.size() > PLACED_MEMORY;
      }
   };
   private final Map<UUID, Long> lastMoved = new HashMap<>();
   private BukkitTask playtimeTask;

   public QuestListener(QuestService quests) {
      this.quests = quests;
   }

   public void start(JavaPlugin plugin) {
      Bukkit.getPluginManager().registerEvents(this, plugin);
      this.playtimeTask = Bukkit.getScheduler().runTaskTimer(plugin, this::countPlaytime, 1200L, 1200L);
   }

   public void stop() {
      if (this.playtimeTask != null) {
         this.playtimeTask.cancel();
      }
   }

   private static String key(Block block) {
      return block.getWorld().getName() + ":" + block.getX() + ":" + block.getY() + ":" + block.getZ();
   }

   private static String name(Enum<?> value) {
      return value.name().toLowerCase(Locale.ROOT);
   }

   private static String name(ItemStack item) {
      return item.getType().name().toLowerCase(Locale.ROOT);
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onPlace(BlockPlaceEvent event) {
      this.placed.put(key(event.getBlockPlaced()), Boolean.TRUE);
      this.quests.progress(event.getPlayer(), QuestType.PLACE, name(event.getBlockPlaced().getType()), 1L);
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBreak(BlockBreakEvent event) {
      if (this.placed.remove(key(event.getBlock())) != null) {
         return;
      }
      this.quests.progress(event.getPlayer(), QuestType.BREAK, name(event.getBlock().getType()), 1L);
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onKill(EntityDeathEvent event) {
      Player killer = event.getEntity().getKiller();
      if (killer == null || killer.equals(event.getEntity())) {
         return;
      }
      if (event.getEntity() instanceof Player) {
         this.quests.progress(killer, QuestType.KILL_PLAYER, "player", 1L);
      } else {
         this.quests.progress(killer, QuestType.KILL_MOB, name(event.getEntityType()), 1L);
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onFish(PlayerFishEvent event) {
      if (event.getState() == PlayerFishEvent.State.CAUGHT_FISH && event.getCaught() instanceof Item item) {
         this.quests.progress(event.getPlayer(), QuestType.FISH, name(item.getItemStack()), item.getItemStack().getAmount());
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onCraft(CraftItemEvent event) {
      if (!(event.getWhoClicked() instanceof Player player) || event.getCurrentItem() == null) {
         return;
      }
      ItemStack result = event.getRecipe().getResult();
      int crafts = 1;
      if (event.isShiftClick()) {
         // shift-click crafts as many times as the scarcest ingredient allows
         crafts = Integer.MAX_VALUE;
         for (ItemStack ingredient : event.getInventory().getMatrix()) {
            if (ingredient != null && !ingredient.getType().isAir()) {
               crafts = Math.min(crafts, ingredient.getAmount());
            }
         }
         crafts = crafts == Integer.MAX_VALUE ? 1 : crafts;
      }
      this.quests.progress(player, QuestType.CRAFT, name(result), (long)result.getAmount() * crafts);
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onSmelt(FurnaceExtractEvent event) {
      this.quests.progress(event.getPlayer(), QuestType.SMELT, name(event.getItemType()), event.getItemAmount());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onEat(PlayerItemConsumeEvent event) {
      this.quests.progress(event.getPlayer(), QuestType.EAT, name(event.getItem()), 1L);
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBreed(EntityBreedEvent event) {
      if (event.getBreeder() instanceof Player player) {
         this.quests.progress(player, QuestType.BREED, name(event.getEntityType()), 1L);
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onEnchant(EnchantItemEvent event) {
      this.quests.progress(event.getEnchanter(), QuestType.ENCHANT, name(event.getItem()), 1L);
   }

   /** Counts whole blocks walked on foot (not flying, gliding, riding or swimming). */
   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onMove(PlayerMoveEvent event) {
      Location from = event.getFrom();
      Location to = event.getTo();
      if (from.getBlockX() == to.getBlockX() && from.getBlockZ() == to.getBlockZ()) {
         return;
      }
      Player player = event.getPlayer();
      this.lastMoved.put(player.getUniqueId(), System.currentTimeMillis());
      if (!player.isFlying() && !player.isGliding() && !player.isInsideVehicle() && !player.isSwimming() && from.getWorld() == to.getWorld()) {
         this.quests.progress(player, QuestType.WALK, "walk", 1L);
      }
   }

   private void countPlaytime() {
      long now = System.currentTimeMillis();
      for (Player player : Bukkit.getOnlinePlayers()) {
         Long moved = this.lastMoved.get(player.getUniqueId());
         if (moved != null && now - moved < AFK_MILLIS) {
            this.quests.progress(player, QuestType.PLAYTIME, "playtime", 1L);
         }
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent event) {
      this.lastMoved.remove(event.getPlayer().getUniqueId());
   }
}
