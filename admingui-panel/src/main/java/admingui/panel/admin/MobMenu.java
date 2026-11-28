package admingui.panel.admin;

import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.gui.PagedMenu;
import admingui.panel.text.Messages;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Every mob that has a spawn egg. Left: spawn 1, right: 5, shift: 10. */
public final class MobMenu extends PagedMenu<EntityType> {
   public MobMenu(Player viewer, Menu parent) {
      super(viewer, 6, Messages.get(viewer, "tools.menu.mobs"), parent);
   }

   static Material egg(EntityType type) {
      return Material.matchMaterial(type.getKey().getKey() + "_spawn_egg");
   }

   @Override
   protected List<EntityType> entries() {
      List<EntityType> list = new ArrayList<>();
      for (EntityType type : EntityType.values()) {
         if (type != EntityType.UNKNOWN && type.isSpawnable() && type.isAlive() && egg(type) != null) {
            list.add(type);
         }
      }
      list.sort(Comparator.comparing(t -> t.getKey().getKey()));
      return list;
   }

   @Override
   protected ItemStack icon(EntityType type) {
      return ItemBuilder.of(egg(type)).name("&a" + Tools.pretty(type.getKey().getKey())).lore("&eLeft: 1  &eRight: 5  &eShift: 10").build();
   }

   @Override
   protected void onEntryClick(EntityType type, Click click) {
      int count = click.shift() ? 10 : click.right() ? 5 : 1;
      int spawned = AdminCommands.spawn(this.viewer, type, count);
      Tools.ok(this.viewer, "Spawned " + spawned + " " + Tools.pretty(type.getKey().getKey()) + ".");
   }
}
