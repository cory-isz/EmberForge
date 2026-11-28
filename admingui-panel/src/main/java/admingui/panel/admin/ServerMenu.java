package admingui.panel.admin;

import admingui.panel.gui.ChatPrompt;
import admingui.panel.gui.ConfirmMenu;
import admingui.panel.gui.Gui;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.text.Messages;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** Server controls: status, saving, whitelist, broadcast, kick everyone and stop. */
public final class ServerMenu extends Menu {
   private final Menu parent;

   public ServerMenu(Player viewer, Menu parent) {
      super(viewer, 3, Messages.get(viewer, "tools.menu.server"));
      this.parent = parent;
   }

   @Override
   protected void render() {
      Player p = this.viewer;
      Runtime rt = Runtime.getRuntime();
      long usedMb = (rt.totalMemory() - rt.freeMemory()) / 1_048_576L;
      long maxMb = rt.maxMemory() / 1_048_576L;
      int entities = 0;
      int chunks = 0;
      for (World w : Bukkit.getWorlds()) {
         entities += w.getEntityCount();
         chunks += w.getLoadedChunks().length;
      }
      this.set(4, ItemBuilder.of(Material.BEACON).name("&b&lServer status")
         .lore("&7Version: &f" + Bukkit.getMinecraftVersion())
         .lore("&7TPS: &f" + Tools.tps(true))
         .lore("&7Memory: &f" + usedMb + " / " + maxMb + " MB")
         .lore("&7Players: &f" + Bukkit.getOnlinePlayers().size() + " / " + Bukkit.getMaxPlayers())
         .lore("&7Entities: &f" + entities + "  &7Chunks: &f" + chunks)
         .lore("&eClick to refresh").build(), c -> this.refresh());

      this.set(10, ItemBuilder.of(Material.CHEST_MINECART).name("&aSave all worlds").build(), c -> {
         for (World w : Bukkit.getWorlds()) {
            w.save();
         }
         Bukkit.savePlayers();
         Tools.ok(p, "All worlds and players saved.");
      });
      boolean wl = Bukkit.hasWhitelist();
      this.set(11, ItemBuilder.of(Material.PAPER).name("&fWhitelist: " + (wl ? "&aON" : "&cOFF")).lore("&eClick to toggle").build(), c -> {
         Bukkit.setWhitelist(!wl);
         this.refresh();
      });
      this.set(12, ItemBuilder.of(Material.BELL).name("&eBroadcast").lore("&7Send a message to everyone").build(),
         c -> ChatPrompt.ask(p, "tools.prompt.broadcast", 60, text -> Bukkit.broadcast(Messages.get("tools.broadcast", "text", text))));
      this.set(13, ItemBuilder.of(Material.PAPER).name("&fClear chat").lore("&7Clears chat for everyone").build(), c -> AdminCommands.clearChat(p.getName()));
      if (Tools.can(p, "kickall")) {
         this.set(14, ItemBuilder.of(Material.IRON_BOOTS).name("&cKick everyone").lore("&7Staff stay online").build(),
            c -> ConfirmMenu.open(p, ItemBuilder.of(Material.IRON_BOOTS).name("&cKick everyone?").build(), () -> AdminCommands.kickAll(p, "Kicked by staff"), this::open));
      }
      this.set(15, ItemBuilder.of(Material.ARMOR_STAND).name("&6Remove dropped items").lore("&7Clears items lying on the ground in every world").build(), c -> {
         int removed = 0;
         for (World w : Bukkit.getWorlds()) {
            for (var item : w.getEntitiesByClass(org.bukkit.entity.Item.class)) {
               item.remove();
               removed++;
            }
         }
         Tools.ok(p, "Removed " + removed + " dropped item" + (removed == 1 ? "" : "s") + ".");
      });
      if (p.isOp()) {
         this.set(16, ItemBuilder.of(Material.REDSTONE_BLOCK).name("&4&lStop server").lore("&7Saves everything, then stops").build(),
            c -> ConfirmMenu.open(p, ItemBuilder.of(Material.REDSTONE_BLOCK).name("&4Stop the server?").build(), Bukkit::shutdown, this::open));
      }
      this.set(22, Gui.back(), c -> this.parent.open());
      this.fillEmpty(Gui.filler());
   }
}
