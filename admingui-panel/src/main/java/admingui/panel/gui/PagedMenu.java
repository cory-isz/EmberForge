package admingui.panel.gui;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * A menu listing any number of entries across pages. The top rows hold entries, the bottom row holds
 * previous/next, a back or close button in the middle, and whatever {@link #renderFooter()} adds.
 */
public abstract class PagedMenu<T> extends Menu {
   private final Menu parent;
   private int page;

   protected PagedMenu(Player viewer, int rows, Component title, Menu parent) {
      super(viewer, Math.max(2, rows), title);
      this.parent = parent;
   }

   protected abstract List<T> entries();

   protected abstract ItemStack icon(T entry);

   protected abstract void onEntryClick(T entry, Click click);

   /** Adds extra bottom-row buttons. Free slots: {@code footer(0..2)} and {@code footer(6..8)}. */
   protected void renderFooter() {
   }

   /** Shown in the middle of the page when there are no entries. */
   protected ItemStack emptyIcon() {
      return Gui.empty();
   }

   /**
    * Return true to lay entries out neatly: each row of entries is centered, and when the page has spare rows
    * the entries sit in the middle instead of the top. Pair it with {@link #rowsFor(int)} for a menu that fits.
    */
   protected boolean tidy() {
      return false;
   }

   /** Menu rows that fit {@code count} entries with a spare row above them and the button row below (3 to 6). */
   public static int rowsFor(int count) {
      int used = Math.max(1, (count + 8) / 9);
      return Math.min(6, used + 2);
   }

   /** Where entry {@code index} (of {@code shown} on this page) goes when the menu is tidy. */
   static int tidySlot(int index, int shown, int entryRows) {
      int usedRows = (shown + 8) / 9;
      int top = Math.max(0, (entryRows - usedRows + 1) / 2);
      int row = index / 9;
      int inRow = Math.min(9, shown - row * 9);
      return (top + row) * 9 + (9 - inRow) / 2 + index % 9;
   }

   /** Slot in the bottom row, 0-8. */
   protected final int footer(int column) {
      return this.size() - 9 + column;
   }

   @Override
   protected final void render() {
      List<T> entries = this.entries();
      int perPage = this.size() - 9;
      int pages = Math.max(1, (entries.size() + perPage - 1) / perPage);
      this.page = Math.max(0, Math.min(this.page, pages - 1));

      int start = this.page * perPage;
      int shown = Math.max(0, Math.min(perPage, entries.size() - start));
      boolean tidy = this.tidy();
      for (int i = 0; i < shown; i++) {
         T entry = entries.get(start + i);
         this.set(tidy ? tidySlot(i, shown, perPage / 9) : i, this.icon(entry), click -> this.onEntryClick(entry, click));
      }
      if (entries.isEmpty()) {
         this.set(tidy ? (perPage / 9 / 2) * 9 + 4 : perPage / 2, this.emptyIcon());
      }

      if (this.page > 0) {
         this.set(this.footer(3), Gui.previous(this.page, pages), click -> {
            this.page--;
            this.refresh();
         });
      }
      if (this.page < pages - 1) {
         this.set(this.footer(5), Gui.next(this.page + 2, pages), click -> {
            this.page++;
            this.refresh();
         });
      }

      if (this.parent != null) {
         this.set(this.footer(4), Gui.back(), click -> this.parent.open());
      } else {
         this.set(this.footer(4), Gui.close(), click -> this.close());
      }

      this.renderFooter();
      for (int column = 0; column < 9; column++) {
         this.fillSlots(List.of(this.footer(column)), Gui.filler());
      }
   }
}
