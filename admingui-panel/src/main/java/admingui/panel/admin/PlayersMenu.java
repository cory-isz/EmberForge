package admingui.panel.admin;

import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.gui.PagedMenu;
import admingui.panel.text.Messages;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Every online player as a head; click one to manage them. */
public final class PlayersMenu extends PagedMenu<Player> {
   public PlayersMenu(Player viewer, Menu parent) {
      super(viewer, 6, Messages.get(viewer, "tools.menu.players"), parent);
   }

   @Override
   protected List<Player> entries() {
      List<Player> list = new ArrayList<>(Bukkit.getOnlinePlayers());
      list.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
      return list;
   }

   @Override
   protected ItemStack icon(Player target) {
      return ItemBuilder.of(Material.PLAYER_HEAD).skull(target).name("&b" + target.getName())
         .lore("&7Health: &f" + Math.round(target.getHealth()) + "  &7Food: &f" + target.getFoodLevel())
         .lore("&7World: &f" + target.getWorld().getName())
         .lore("&7Mode: &f" + Tools.modeName(target.getGameMode()))
         .lore("&7Ping: &f" + target.getPing() + "ms")
         .lore("&eClick to manage").build();
   }

   @Override
   protected void onEntryClick(Player target, Click click) {
      if (target.isOnline()) {
         new PlayerMenu(this.viewer, this, target).open();
      } else {
         this.refresh();
      }
   }
}
