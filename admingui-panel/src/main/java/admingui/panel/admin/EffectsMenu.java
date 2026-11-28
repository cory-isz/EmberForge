package admingui.panel.admin;

import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.gui.PagedMenu;
import admingui.panel.text.Messages;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Potion effects for a player. Left: level I for 5 minutes, right: level II, shift: remove. */
public final class EffectsMenu extends PagedMenu<PotionEffectType> {
   private final Player target;

   public EffectsMenu(Player viewer, Menu parent, Player target) {
      super(viewer, 6, Messages.get(viewer, "tools.menu.effects", "player", target.getName()), parent);
      this.target = target;
   }

   @Override
   protected List<PotionEffectType> entries() {
      List<PotionEffectType> list = new ArrayList<>();
      Registry.EFFECT.forEach(list::add);
      list.sort(Comparator.comparing(e -> e.getKey().getKey()));
      return list;
   }

   @Override
   protected ItemStack icon(PotionEffectType type) {
      PotionEffect active = this.target.getPotionEffect(type);
      return ItemBuilder.of(active != null ? Material.POTION : Material.GLASS_BOTTLE).name((active != null ? "&a" : "&f") + Tools.pretty(type.getKey().getKey()))
         .lore(active != null ? "&7Active: level " + (active.getAmplifier() + 1) + (active.isInfinite() ? "" : ", " + active.getDuration() / 20 + "s left") : "&7Not active")
         .lore("&eLeft: level I  &eRight: level II").lore("&eShift: remove").glow(active != null).build();
   }

   @Override
   protected void onEntryClick(PotionEffectType type, Click click) {
      if (!this.target.isOnline()) {
         Messages.send(this.viewer, "player-offline");
         return;
      }
      if (click.shift()) {
         this.target.removePotionEffect(type);
      } else {
         this.target.addPotionEffect(new PotionEffect(type, 20 * 60 * 5, click.right() ? 1 : 0));
      }
      this.refresh();
   }

   @Override
   protected void renderFooter() {
      this.set(this.footer(0), ItemBuilder.of(Material.MILK_BUCKET).name("&fRemove all effects").build(), click -> {
         Tools.clearEffects(this.target);
         this.refresh();
      });
   }
}
