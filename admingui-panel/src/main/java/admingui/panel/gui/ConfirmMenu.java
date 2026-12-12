package admingui.panel.gui;

import admingui.panel.text.Messages;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** "Are you sure?" dialog. Use before anything destructive, like deleting a home or a warp. */
public final class ConfirmMenu extends Menu {
   private final ItemStack subject;
   private final Runnable onConfirm;
   private final Runnable onCancel;
   /** Set on the first click, so a fast double click can't confirm twice before the menu closes. */
   private boolean answered;

   private ConfirmMenu(Player viewer, ItemStack subject, Runnable onConfirm, Runnable onCancel) {
      super(viewer, 3, Messages.get(viewer, "gui.confirm.title"));
      this.subject = subject;
      this.onConfirm = onConfirm;
      this.onCancel = onCancel;
   }

   /**
    * @param subject  item shown in the middle so the player can see what they are confirming
    * @param onCancel runs on "cancel"; pass something like {@code parent::open} to go back, or null to just close
    */
   public static void open(Player viewer, ItemStack subject, Runnable onConfirm, Runnable onCancel) {
      new ConfirmMenu(viewer, subject, onConfirm, onCancel).open();
   }

   @Override
   protected void render() {
      this.set(11, ItemBuilder.of(Material.LIME_CONCRETE).name(Messages.raw("gui.confirm.confirm")).lore(Messages.rawList("gui.confirm.confirm-lore")).build(), click -> {
         if (this.answered) {
            return;
         }
         this.answered = true;
         this.close();
         this.onConfirm.run();
      });
      if (this.subject != null) {
         this.set(13, this.subject);
      }
      this.set(15, ItemBuilder.of(Material.RED_CONCRETE).name(Messages.raw("gui.confirm.cancel")).build(), click -> {
         if (this.answered) {
            return;
         }
         this.answered = true;
         if (this.onCancel != null) {
            this.onCancel.run();
         } else {
            this.close();
         }
      });
      this.fillEmpty(Gui.filler());
   }
}
