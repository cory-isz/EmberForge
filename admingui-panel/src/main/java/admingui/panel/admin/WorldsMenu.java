package admingui.panel.admin;

import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.gui.PagedMenu;
import admingui.panel.text.Messages;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Loaded worlds. Left click teleports to the world's spawn, right click opens its gamerules. */
public final class WorldsMenu extends PagedMenu<World> {
   public WorldsMenu(Player viewer, Menu parent) {
      super(viewer, 4, Messages.get(viewer, "tools.menu.worlds"), parent);
   }

   @Override
   protected List<World> entries() {
      return Bukkit.getWorlds();
   }

   @Override
   protected ItemStack icon(World world) {
      Material icon = switch (world.getEnvironment()) {
         case NETHER -> Material.NETHERRACK;
         case THE_END -> Material.END_STONE;
         default -> Material.GRASS_BLOCK;
      };
      long time = world.getTime();
      return ItemBuilder.of(icon).name("&a" + world.getName())
         .lore("&7Type: &f" + Tools.pretty(world.getEnvironment().name()))
         .lore("&7Players: &f" + world.getPlayers().size())
         .lore("&7Time: &f" + (time < 12300 || time > 23850 ? "Day" : "Night") + " &8(" + time + ")")
         .lore("&7Weather: &f" + (world.isThundering() ? "Thunder" : world.hasStorm() ? "Rain" : "Clear"))
         .lore("&7Loaded chunks: &f" + world.getLoadedChunks().length)
         .lore("").lore("&eLeft: teleport to spawn").lore("&eRight: gamerules")
         .glow(world.equals(this.viewer.getWorld())).build();
   }

   @Override
   protected void onEntryClick(World world, Click click) {
      if (click.right()) {
         if (Tools.check(this.viewer, "gamerules")) {
            new GameRulesMenu(this.viewer, this, world).open();
         }
      } else if (Tools.check(this.viewer, "tpw")) {
         this.close();
         this.viewer.teleport(world.getSpawnLocation());
      }
   }
}
