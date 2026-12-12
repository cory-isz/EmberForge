package admingui.panel.essentials;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * A 6-row (54 slot) ender chest. Rows 1-3 are the player's normal vanilla ender chest, so nothing already in it is
 * lost and turning this feature off gives the vanilla chest back as it was. Rows 4-6 are saved in
 * {@code enderchest/<uuid>.yml}.
 *
 * Anything that opens a player's vanilla ender chest (the block, /ec, staff tools) opens this instead. There is only
 * one open copy per owner, shared by every viewer, and it's written back when the last viewer closes it, when the
 * owner quits, or when the server stops, so items can't be duplicated between two copies.
 */
public final class BigEnderChest implements Listener {
   public static final int VANILLA_SLOTS = 27;
   public static final int SIZE = 54;

   private final JavaPlugin plugin;
   private final File folder;
   private final Map<UUID, Inventory> open = new HashMap<>();

   public BigEnderChest(JavaPlugin plugin) {
      this.plugin = plugin;
      this.folder = new File(plugin.getDataFolder(), "enderchest");
   }

   /** Marks our inventories, and knows whose they are. */
   public static final class Holder implements InventoryHolder {
      private final UUID owner;
      private Inventory inventory;

      Holder(UUID owner) {
         this.owner = owner;
      }

      public UUID owner() {
         return this.owner;
      }

      @Override
      public Inventory getInventory() {
         return this.inventory;
      }
   }

   private static boolean on() {
      return Features.enabled(Features.Module.ENDERCHEST);
   }

   /** Opens {@code owner}'s 6-row ender chest for {@code viewer} (the same player or staff). */
   public void open(Player viewer, Player owner) {
      Inventory inventory = this.open.get(owner.getUniqueId());
      if (inventory == null) {
         Holder holder = new Holder(owner.getUniqueId());
         String title = viewer.equals(owner) ? "Ender Chest" : owner.getName() + "'s Ender Chest";
         inventory = Bukkit.createInventory(holder, SIZE, Component.text(title, NamedTextColor.DARK_PURPLE));
         holder.inventory = inventory;
         ItemStack[] vanilla = owner.getEnderChest().getContents();
         for (int i = 0; i < VANILLA_SLOTS && i < vanilla.length; i++) {
            inventory.setItem(i, vanilla[i]);
         }
         ItemStack[] extra = this.loadExtra(owner.getUniqueId());
         for (int i = 0; i < extra.length; i++) {
            inventory.setItem(VANILLA_SLOTS + i, extra[i]);
         }
         this.open.put(owner.getUniqueId(), inventory);
      }
      viewer.openInventory(inventory);
   }

   /** The open copy of {@code owner}'s chest, or null when nobody has it open. */
   public Inventory openCopy(UUID owner) {
      return this.open.get(owner);
   }

   /** Writes the open copy back (rows 1-3 to the vanilla chest, rows 4-6 to disk) and forgets it. */
   private void writeBack(UUID ownerId, Inventory inventory) {
      if (this.open.get(ownerId) != inventory) {
         return; // already written back
      }
      this.open.remove(ownerId);
      Player owner = Bukkit.getPlayer(ownerId);
      if (owner != null) {
         Inventory vanilla = owner.getEnderChest();
         for (int i = 0; i < VANILLA_SLOTS && i < vanilla.getSize(); i++) {
            vanilla.setItem(i, inventory.getItem(i));
         }
      } else {
         // can't happen (we write back on quit), but never drop the items: keep all 54 slots in the file
         this.plugin.getLogger().warning("Ender chest of offline player " + ownerId + " saved to its file in full");
      }
      ItemStack[] extra = new ItemStack[SIZE - VANILLA_SLOTS];
      for (int i = 0; i < extra.length; i++) {
         extra[i] = inventory.getItem(VANILLA_SLOTS + i);
      }
      ItemStack[] lost = new ItemStack[VANILLA_SLOTS];
      if (owner == null) {
         for (int i = 0; i < VANILLA_SLOTS; i++) {
            lost[i] = inventory.getItem(i);
         }
      }
      this.saveExtra(ownerId, extra, lost);
   }

   /** Closes the chest for everyone looking at it; the last close writes it back. */
   private void closeFor(UUID owner) {
      Inventory inventory = this.open.get(owner);
      if (inventory == null) {
         return;
      }
      for (HumanEntity viewer : new ArrayList<>(inventory.getViewers())) {
         viewer.closeInventory();
      }
      this.writeBack(owner, inventory); // in case closing didn't fire an event
   }

   public void shutdown() {
      for (UUID owner : new ArrayList<>(this.open.keySet())) {
         this.closeFor(owner);
      }
   }

   private File fileOf(UUID owner) {
      return new File(this.folder, owner + ".yml");
   }

   ItemStack[] loadExtra(UUID owner) {
      ItemStack[] extra = new ItemStack[SIZE - VANILLA_SLOTS];
      File file = this.fileOf(owner);
      if (!file.exists()) {
         return extra;
      }
      YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
      for (int i = 0; i < extra.length; i++) {
         extra[i] = yaml.getItemStack("slots." + i);
      }
      return extra;
   }

   private void saveExtra(UUID owner, ItemStack[] extra, ItemStack[] vanillaIfOffline) {
      YamlConfiguration yaml = new YamlConfiguration();
      for (int i = 0; i < extra.length; i++) {
         if (extra[i] != null && !extra[i].getType().isAir()) {
            yaml.set("slots." + i, extra[i]);
         }
      }
      for (int i = 0; i < vanillaIfOffline.length; i++) {
         if (vanillaIfOffline[i] != null && !vanillaIfOffline[i].getType().isAir()) {
            yaml.set("unreturned-vanilla-slots." + i, vanillaIfOffline[i]);
         }
      }
      File file = this.fileOf(owner);
      try {
         Files.createDirectories(this.folder.toPath());
         File temp = new File(this.folder, owner + ".yml.tmp");
         Files.writeString(temp.toPath(), yaml.saveToString(), StandardCharsets.UTF_8);
         try {
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
         }
      } catch (IOException e) {
         this.plugin.getLogger().log(Level.SEVERE, "Could not save the ender chest of " + owner, e);
      }
   }

   // ---- events ----

   @EventHandler(priority = EventPriority.HIGH)
   public void onBlockClick(PlayerInteractEvent event) {
      Block block = event.getClickedBlock();
      if (!on() || event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND
         || block == null || block.getType() != Material.ENDER_CHEST
         || event.useInteractedBlock() == Event.Result.DENY // a protection plugin said no
         || event.getPlayer().isSneaking() && !event.getPlayer().getInventory().getItemInMainHand().getType().isAir()) {
         return;
      }
      event.setUseInteractedBlock(Event.Result.DENY);
      event.setUseItemInHand(Event.Result.DENY);
      this.open(event.getPlayer(), event.getPlayer());
   }

   /** Something else (/ec, staff tools, another plugin) opened a vanilla ender chest: show the 6-row one instead. */
   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onOpen(InventoryOpenEvent event) {
      Inventory inventory = event.getInventory();
      if (!on() || inventory.getType() != InventoryType.ENDER_CHEST || inventory.getHolder() instanceof Holder
         || !(inventory.getHolder() instanceof Player owner) || !(event.getPlayer() instanceof Player viewer)) {
         return;
      }
      event.setCancelled(true);
      Bukkit.getScheduler().runTask(this.plugin, () -> {
         if (viewer.isOnline() && owner.isOnline()) {
            this.open(viewer, owner);
         }
      });
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onClose(InventoryCloseEvent event) {
      Inventory inventory = event.getInventory();
      if (!(inventory.getHolder() instanceof Holder holder)) {
         return;
      }
      // the viewer closing is still in the viewer list during this event
      boolean othersStillLooking = inventory.getViewers().stream().anyMatch(v -> !v.equals(event.getPlayer()));
      if (!othersStillLooking) {
         this.writeBack(holder.owner(), inventory);
      }
   }

   /** Before the server saves the quitting player: write their chest back, and let go of any chest they were viewing. */
   @EventHandler(priority = EventPriority.LOWEST)
   public void onQuit(PlayerQuitEvent event) {
      this.closeFor(event.getPlayer().getUniqueId());
      Inventory top = event.getPlayer().getOpenInventory().getTopInventory();
      if (top != null && top.getHolder() instanceof Holder) {
         event.getPlayer().closeInventory();
      }
   }
}
