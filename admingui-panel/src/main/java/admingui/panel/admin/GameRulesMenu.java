package admingui.panel.admin;

import admingui.panel.gui.ChatPrompt;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.gui.PagedMenu;
import admingui.panel.text.Messages;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.bukkit.GameRule;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Every gamerule of one world. Yes/no rules toggle on click; number rules ask for a value. */
public final class GameRulesMenu extends PagedMenu<GameRule<?>> {
   private final World world;

   public GameRulesMenu(Player viewer, Menu parent, World world) {
      super(viewer, 6, Messages.get(viewer, "tools.menu.gamerules", "world", world.getName()), parent);
      this.world = world;
   }

   @Override
   protected List<GameRule<?>> entries() {
      List<GameRule<?>> rules = new ArrayList<>();
      for (GameRule<?> rule : GameRule.values()) {
         if ((rule.getType() == Boolean.class || rule.getType() == Integer.class) && readable(rule)) {
            rules.add(rule);
         }
      }
      rules.sort(Comparator.comparing(GameRule::getName));
      return rules;
   }

   /** False for rules this world can't use (e.g. experimental rules whose feature isn't turned on). */
   private boolean readable(GameRule<?> rule) {
      try {
         return this.world.getGameRuleValue(rule) != null;
      } catch (RuntimeException e) {
         return false;
      }
   }

   @Override
   protected ItemStack icon(GameRule<?> rule) {
      Object value = this.world.getGameRuleValue(rule);
      Object def = this.world.getGameRuleDefault(rule);
      String name = Tools.pretty(rule.getName());
      if (rule.getType() == Boolean.class) {
         boolean on = Boolean.TRUE.equals(value);
         return ItemBuilder.of(on ? Material.LIME_DYE : Material.GRAY_DYE).name((on ? "&a" : "&c") + name)
            .lore("&7Now: " + (on ? "&aON" : "&cOFF") + "  &8(default " + (Boolean.TRUE.equals(def) ? "on" : "off") + ")")
            .lore("&eClick to toggle").build();
      }
      return ItemBuilder.of(Material.COMPARATOR).name("&b" + name)
         .lore("&7Now: &f" + value + "  &8(default " + def + ")")
         .lore("&eLeft: +1  &eRight: -1").lore("&eShift: type a value").build();
   }

   @Override
   @SuppressWarnings("unchecked")
   protected void onEntryClick(GameRule<?> rule, Click click) {
      if (rule.getType() == Boolean.class) {
         GameRule<Boolean> r = (GameRule<Boolean>) rule;
         this.world.setGameRule(r, !Boolean.TRUE.equals(this.world.getGameRuleValue(r)));
         this.refresh();
         return;
      }
      GameRule<Integer> r = (GameRule<Integer>) rule;
      if (click.shift()) {
         ChatPrompt.ask(this.viewer, "tools.prompt.number", 60, input -> {
            try {
               this.world.setGameRule(r, Integer.parseInt(input.trim()));
               Tools.ok(this.viewer, Tools.pretty(r.getName()) + " set to " + input.trim() + ".");
            } catch (RuntimeException e) {
               Tools.error(this.viewer, "That isn't a valid number for this rule.");
            }
            this.open();
         }, "rule", Tools.pretty(r.getName()));
         return;
      }
      Integer now = this.world.getGameRuleValue(r);
      try {
         this.world.setGameRule(r, Math.max(0, (now == null ? 0 : now) + (click.right() ? -1 : 1)));
      } catch (RuntimeException e) {
         Tools.error(this.viewer, "That value isn't allowed for this rule.");
      }
      this.refresh();
   }
}
