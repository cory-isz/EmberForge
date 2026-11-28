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
      for (int i = 0; i < perPage && start + i < entries.size(); i++) {
         T entry = entries.get(start + i);
         this.set(i, this.icon(entry), click -> this.onEntryClick(entry, click));
      }
      if (entries.isEmpty()) {
         this.set(perPage / 2, this.emptyIcon());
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
