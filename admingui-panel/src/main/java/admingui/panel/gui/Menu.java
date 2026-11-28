package admingui.panel.gui;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * A chest menu. Each slot holds an item and, optionally, what happens when it is clicked.
 *
 * Clicks are routed by slot through {@link MenuListener}, never by item name or material, so renaming an item
 * in a config can't break a button. Players can never take, drop or drag items in or out of a menu.
 *
 * Subclasses fill the menu in {@link #render()}, which runs on every {@link #open} and {@link #refresh}.
 */
public abstract class Menu implements InventoryHolder {
   private final Map<Integer, Consumer<Click>> handlers = new HashMap<>();
   private final Inventory inventory;
   protected final Player viewer;

   /** What a click looked like: who, which slot and which mouse button/modifier. */
   public record Click(Player player, int slot, ClickType type) {
      public boolean shift() {
         return this.type.isShiftClick();
      }

      public boolean right() {
         return this.type.isRightClick();
      }
   }

   protected Menu(Player viewer, int rows, Component title) {
      this.viewer = viewer;
      this.inventory = Bukkit.createInventory(this, Math.max(1, Math.min(6, rows)) * 9, title);
   }

   /** Fills the menu. Called before the menu is shown and on every refresh. */
   protected abstract void render();

   /** Called when the viewer closes the menu (or another menu replaces it). */
   protected void onClose() {
   }

   public final void open() {
      this.refresh();
      this.viewer.openInventory(this.inventory);
   }

   /** Clears and re-renders the menu in place, without closing and reopening it (no cursor reset). */
   public final void refresh() {
      this.handlers.clear();
      this.inventory.clear();
      this.render();
   }

   protected final void set(int slot, ItemStack item) {
      this.set(slot, item, null);
   }

   protected final void set(int slot, ItemStack item, Consumer<Click> onClick) {
      if (slot < 0 || slot >= this.inventory.getSize()) {
         return;
      }
      this.inventory.setItem(slot, item);
      if (onClick == null) {
         this.handlers.remove(slot);
      } else {
         this.handlers.put(slot, onClick);
      }
   }

   /** Puts {@code item} in every empty slot. Useful for glass-pane backgrounds. */
   protected final void fillEmpty(ItemStack item) {
      for (int slot = 0; slot < this.inventory.getSize(); slot++) {
         if (this.inventory.getItem(slot) == null) {
            this.inventory.setItem(slot, item);
         }
      }
   }

   protected final void fillSlots(List<Integer> slots, ItemStack item) {
      for (int slot : slots) {
         if (this.inventory.getItem(slot) == null) {
            this.inventory.setItem(slot, item);
         }
      }
   }

   protected final int size() {
      return this.inventory.getSize();
   }

   protected final int rows() {
      return this.inventory.getSize() / 9;
   }

   /** Closes the menu on the next tick (closing inside a click handler directly can glitch the client). */
   protected final void close() {
      Bukkit.getScheduler().runTask(MenuListener.plugin(), () -> {
         if (this.viewer.getOpenInventory().getTopInventory().getHolder() == this) {
            this.viewer.closeInventory();
         }
      });
   }

   final void handleClick(Click click) {
      Consumer<Click> handler = this.handlers.get(click.slot());
      if (handler != null) {
         handler.accept(click);
      }
   }

   final void handleClose() {
      this.onClose();
   }

   @Override
   public final Inventory getInventory() {
      return this.inventory;
   }
}
