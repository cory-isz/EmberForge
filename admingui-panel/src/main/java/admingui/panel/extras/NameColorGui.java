package admingui.panel.extras;

import admingui.panel.gui.Gui;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.text.Messages;
import java.util.Arrays;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Lets a player pick their chat/tab name color. Colors come from {@code name-color.colors} in config.yml. */
public class NameColorGui extends Menu {
   public static final List<String> DEFAULT_COLORS = Arrays.asList(
      "&f", "&7", "&8", "&0", "&c", "&4", "&6", "&e", "&a", "&2", "&b", "&3", "&9", "&1", "&d", "&5"
   );
   private static final Material[] ICONS = new Material[]{
      Material.WHITE_WOOL, Material.LIGHT_GRAY_WOOL, Material.GRAY_WOOL, Material.BLACK_WOOL,
      Material.RED_WOOL, Material.RED_CONCRETE, Material.ORANGE_WOOL, Material.YELLOW_WOOL,
      Material.LIME_WOOL, Material.GREEN_WOOL, Material.LIGHT_BLUE_WOOL, Material.CYAN_WOOL,
      Material.BLUE_WOOL, Material.BLUE_CONCRETE, Material.MAGENTA_WOOL, Material.PURPLE_WOOL
   };
   private static final int[] SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
   private final CombinedPlugin plugin;

   private NameColorGui(Player viewer, CombinedPlugin plugin) {
      super(viewer, 5, Messages.get(viewer, "namecolor.menu.title"));
      this.plugin = plugin;
   }

   public static void open(Player viewer, CombinedPlugin plugin) {
      if (!viewer.isOp() && !viewer.hasPermission("adminpanel.namecolor")) {
         Messages.send(viewer, "no-permission");
         return;
      }
      new NameColorGui(viewer, plugin).open();
   }

   @Override
   protected void render() {
      List<String> colors = this.plugin.getConfig().getStringList("name-color.colors");
      if (colors.isEmpty()) {
         colors = DEFAULT_COLORS;
      }

      String current = this.plugin.data() == null ? "" : this.plugin.data().getNameColor(this.viewer.getUniqueId());
      for (int i = 0; i < colors.size() && i < SLOTS.length; i++) {
         String color = colors.get(i);
         this.set(SLOTS[i], ItemBuilder.of(ICONS[i % ICONS.length])
            .name(color + Messages.raw("namecolor.menu.icon-name").replace("<code>", color.replace("&", "")))
            .lore(Messages.raw("namecolor.menu.preview") + color + this.viewer.getName())
            .lore(color.equalsIgnoreCase(current) ? Messages.raw("namecolor.menu.selected") : Messages.raw("namecolor.menu.click"))
            .glow(color.equalsIgnoreCase(current))
            .build(), click -> {
            if (this.plugin.nameColors() != null) {
               this.plugin.nameColors().setColor(this.viewer, color);
               this.refresh();
            }
         });
      }

      this.set(40, Gui.close(), click -> this.close());
      this.fillEmpty(Gui.filler());
   }
}
