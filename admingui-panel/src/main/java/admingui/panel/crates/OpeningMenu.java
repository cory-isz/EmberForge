package admingui.panel.crates;

import admingui.panel.gui.Gui;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.text.Messages;
import admingui.panel.text.Text;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

/**
 * The opening animation. The prize was already picked (and saved) by {@link CrateService#open} before this menu
 * exists; the reel is built so it stops on that prize. Closing the menu, logging out or a server stop skips
 * straight to the end and hands the same prize over.
 */
final class OpeningMenu extends Menu {
   private static final int CENTER = 13;

   private final CrateService service;
   private final Crate crate;
   private final CrateReward reward;
   private final List<Integer> delays = new ArrayList<>();
   private final List<ItemStack> reel = new ArrayList<>();
   private int step;
   private int waited;
   private boolean finished;
   private boolean revealed;
   private BukkitTask task;
   private final boolean atCrate;

   OpeningMenu(CrateService service, Player viewer, Crate crate, CrateReward reward, List<CrateReward> pool, boolean atCrate) {
      super(viewer, 3, Messages.get(viewer, "crates.opening-title", "!crate", Text.legacyToMini(crate.name)));
      this.service = service;
      this.crate = crate;
      this.reward = reward;
      this.atCrate = atCrate;

      // fast at first, slowing down towards the end, adding up to the configured duration
      int total = crate.animation == Crate.Animation.INSTANT ? 0 : crate.durationTicks();
      int elapsed = 0;
      while (elapsed < total) {
         double progress = (double)elapsed / total;
         int delay = 1 + (int)(Math.pow(progress, 3) * 7.0);
         this.delays.add(delay);
         elapsed += delay;
      }

      // filler prizes are random picks from the same pool (display only); the stop position holds the real prize
      Map<String, ItemStack> icons = new HashMap<>();
      int length = this.delays.size() + 9;
      for (int i = 0; i < length; i++) {
         CrateReward shown = i == this.delays.size() + 4 ? reward : service.roll(pool);
         this.reel.add(icons.computeIfAbsent(shown.id, unused -> shown.icon()));
      }
   }

   void start() {
      this.open();
      if (this.delays.isEmpty()) {
         this.reveal();
         return;
      }
      this.task = Bukkit.getScheduler().runTaskTimer(this.service.plugin, this::tick, 1L, 1L);
   }

   private void tick() {
      if (this.finished) {
         this.cancelTask();
         return;
      }
      if (!this.viewer.isOnline()) {
         // normally the quit listener finished it already; if not, the saved pick is given on the next join
         this.cancelTask();
         this.service.opening.remove(this.viewer.getUniqueId(), this);
         return;
      }
      if (this.viewer.getOpenInventory().getTopInventory().getHolder() != this) {
         this.finishNow();
         return;
      }
      if (++this.waited < this.delays.get(this.step)) {
         return;
      }
      this.waited = 0;
      this.step++;
      if (this.step >= this.delays.size()) {
         this.reveal();
         return;
      }
      this.service.sound(this.viewer, this.crate.tickSound, 0.6F + 1.2F * this.step / this.delays.size());
      this.refresh();
   }

   private void reveal() {
      this.cancelTask();
      this.step = this.delays.size();
      this.revealed = true;
      this.finished = true;
      this.refresh();
      this.service.revealEffects(this.viewer, this.crate, this.reward);
      this.service.finish(this.viewer, this.crate, this.reward, this);
   }

   /** Skips the animation and gives the prize now. Safe to call more than once. */
   void finishNow() {
      if (this.finished) {
         return;
      }
      this.finished = true;
      this.cancelTask();
      if (this.viewer.isOnline()) {
         this.service.revealEffects(this.viewer, this.crate, this.reward);
      }
      this.service.finish(this.viewer, this.crate, this.reward, this);
   }

   private void cancelTask() {
      if (this.task != null) {
         this.task.cancel();
         this.task = null;
      }
   }

   @Override
   protected void onClose() {
      this.finishNow();
   }

   @Override
   protected void render() {
      ThreadLocalRandom random = ThreadLocalRandom.current();
      Rarity[] rarities = Rarity.values();
      for (int slot = 0; slot < 27; slot++) {
         if (slot >= 9 && slot <= 17) {
            continue;
         }
         Material pane = this.revealed ? this.reward.rarity.pane() : rarities[random.nextInt(rarities.length)].pane();
         this.set(slot, ItemBuilder.of(pane).name(" ").build());
      }
      if (this.crate.animation == Crate.Animation.ROULETTE) {
         for (int i = 0; i < 9; i++) {
            this.set(9 + i, this.reel.get(this.step + i));
         }
      } else {
         for (int slot = 9; slot <= 17; slot++) {
            this.set(slot, ItemBuilder.of(Material.BLACK_STAINED_GLASS_PANE).name(" ").build());
         }
         this.set(CENTER, this.reel.get(this.step + 4));
      }
      ItemStack marker = ItemBuilder.of(Material.HOPPER).name(Messages.raw("crates.opening-marker")).build();
      this.set(4, marker);
      if (!this.revealed) {
         this.set(22, marker);
         return;
      }

      this.set(CENTER, ItemBuilder.of(this.reward.icon()).glow(true).build());
      this.set(22, Gui.close(), click -> this.close());
      this.set(20, ItemBuilder.of(Material.SPYGLASS).name(Messages.raw("crates.preview-button")).build(),
         click -> new PlayerMenus.PreviewMenu(this.service, this.viewer, this.crate, null).open());
      CrateKey key = this.service.key(this.crate.keyId);
      if (key != null && this.service.totalKeys(this.viewer, key.id) > 0) {
         this.set(24, ItemBuilder.of(this.crate.icon).name(Messages.raw("crates.open-again"))
            .lore(Messages.rawList("crates.open-again-lore"), "keys", String.valueOf(this.service.totalKeys(this.viewer, key.id)))
            .glow(true).build(), click -> this.service.open(this.viewer, this.crate, this.atCrate));
      }
   }
}
