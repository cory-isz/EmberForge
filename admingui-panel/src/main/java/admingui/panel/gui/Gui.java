package admingui.panel.gui;

import admingui.panel.text.Messages;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/** Shared buttons (close, back, page arrows, filler) styled from the {@code gui} section of messages.yml. */
public final class Gui {
   private Gui() {
   }

   public static ItemStack filler() {
      return ItemBuilder.of(Messages.raw("gui.filler-material"), Material.GRAY_STAINED_GLASS_PANE).name(" ").build();
   }

   public static ItemStack close() {
      return ItemBuilder.of(Material.BARRIER).name(Messages.raw("gui.close")).build();
   }

   public static ItemStack back() {
      return ItemBuilder.of(Material.ARROW).name(Messages.raw("gui.back")).build();
   }

   public static ItemStack previous(int page, int pages) {
      return ItemBuilder.of(Material.SPECTRAL_ARROW).name(Messages.raw("gui.previous-page"), "page", String.valueOf(page), "pages", String.valueOf(pages)).build();
   }

   public static ItemStack next(int page, int pages) {
      return ItemBuilder.of(Material.SPECTRAL_ARROW).name(Messages.raw("gui.next-page"), "page", String.valueOf(page), "pages", String.valueOf(pages)).build();
   }

   public static ItemStack empty() {
      return ItemBuilder.of(Material.STRUCTURE_VOID).name(Messages.raw("gui.empty")).build();
   }
}
