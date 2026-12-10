package admingui.panel.crates;

import admingui.panel.gui.ChatPrompt;
import admingui.panel.gui.ConfirmMenu;
import admingui.panel.gui.Gui;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.gui.PagedMenu;
import admingui.panel.text.Messages;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** The Crate Management section of the admin panel: crates, rewards, keys, players and the transaction log. */
final class AdminMenus {
   private static final int PROMPT_SECONDS = 90;

   private AdminMenus() {
   }

   private static String mini(String text) {
      return PlayerMenus.mini(text);
   }

   private static String onOff(boolean value) {
      return Messages.raw(value ? "crates.admin.state-on" : "crates.admin.state-off");
   }

   /** Asks for text in chat, then reopens {@code back}. "cancel" (handled by ChatPrompt) just stops. */
   private static void ask(Player viewer, String what, Menu back, Consumer<String> onInput) {
      ChatPrompt.ask(viewer, "crates.admin.prompt", PROMPT_SECONDS, input -> {
         onInput.accept(input);
         back.open();
      }, "what", Messages.raw("crates.admin.what." + what));
   }

   private static Double number(Player viewer, String input, double min, double max) {
      try {
         double value = Double.parseDouble(input.trim().replace(",", ""));
         if (Double.isFinite(value) && value >= min && value <= max) {
            return value;
         }
      } catch (NumberFormatException ignored) {
      }
      Messages.send(viewer, "crates.admin.bad-number", "min", trim(min), "max", trim(max));
      return null;
   }

   private static String trim(double value) {
      return value == Math.rint(value) && Math.abs(value) < 1e15 ? String.valueOf((long) value) : String.valueOf(value);
   }

   private static List<String> lines(String input) {
      return "none".equalsIgnoreCase(input.trim()) ? new ArrayList<>() : new ArrayList<>(Arrays.asList(input.split("\\|", -1)));
   }

   private static ItemStack held(Player viewer) {
      ItemStack hand = viewer.getInventory().getItemInMainHand();
      if (hand.getType().isAir()) {
         Messages.send(viewer, "crates.admin.hold-item");
         return null;
      }
      return hand.clone();
   }

   private static ItemStack button(Material material, String nameKey, String... placeholders) {
      return ItemBuilder.of(material).name(Messages.raw("crates.admin." + nameKey + ".name"), placeholders)
         .lore(Messages.rawList("crates.admin." + nameKey + ".lore"), placeholders).build();
   }

   static boolean guard(Player viewer) {
      if (!CrateService.isAdmin(viewer)) {
         Messages.send(viewer, "crates.no-permission");
         viewer.closeInventory();
         return false;
      }
      return true;
   }

   // ---------------------------------------------------------------- hub

   static final class Hub extends Menu {
      private final CrateService service;
      private final Menu parent;

      Hub(CrateService service, Player viewer, Menu parent) {
         super(viewer, 3, Messages.get(viewer, "crates.admin.hub-title"));
         this.service = service;
         this.parent = parent;
      }

      @Override
      protected void render() {
         this.set(10, button(Material.CHEST, "crates", "count", String.valueOf(this.service.crates.size())),
            click -> new CrateList(this.service, this.viewer, this).open());
         this.set(11, button(Material.TRIPWIRE_HOOK, "keys", "count", String.valueOf(this.service.keys.size())),
            click -> new KeyList(this.service, this.viewer, this).open());
         this.set(12, button(Material.PLAYER_HEAD, "players"), click -> new PlayerList(this.service, this.viewer, this).open());
         this.set(13, button(Material.WRITABLE_BOOK, "log"), click -> new LogMenu(this.service, this.viewer, null, null, this).open());
         this.set(15, button(Material.EMERALD, "shop-toggle", "state", onOff(this.service.shopEnabled)), click -> {
            this.service.shopEnabled = !this.service.shopEnabled;
            this.service.saveDefinitions();
            this.refresh();
         });
         this.set(16, button(Material.ENDER_EYE, "open-menu-toggle", "state", onOff(this.service.openFromMenu)), click -> {
            this.service.openFromMenu = !this.service.openFromMenu;
            this.service.saveDefinitions();
            this.refresh();
         });
         this.set(22, button(Material.REPEATER, "reload"), click -> {
            this.service.reload();
            Messages.send(this.viewer, "crates.admin.reloaded");
            this.refresh();
         });
         if (this.parent != null) {
            this.set(18, Gui.back(), click -> PlayerMenus.back(this.viewer, this.parent));
         } else {
            this.set(18, Gui.close(), click -> this.close());
         }
         this.fillEmpty(Gui.filler());
      }
   }

   // ---------------------------------------------------------------- crates

   static final class CrateList extends PagedMenu<Crate> {
      private final CrateService service;

      CrateList(CrateService service, Player viewer, Menu parent) {
         super(viewer, 6, Messages.get(viewer, "crates.admin.crates-title"), parent);
         this.service = service;
      }

      @Override
      protected List<Crate> entries() {
         return new ArrayList<>(this.service.crates.values());
      }

      @Override
      protected ItemStack icon(Crate crate) {
         return ItemBuilder.of(crate.icon).modelData(crate.modelData).name(crate.name)
            .lore(Messages.rawList("crates.admin.crate-entry"), "id", crate.id, "state", onOff(crate.enabled), "key", crate.keyId,
               "rewards", String.valueOf(crate.rewards.size()), "locations", String.valueOf(crate.locations.size()))
            .glow(crate.enabled).build();
      }

      @Override
      protected void onEntryClick(Crate crate, Click click) {
         new CrateEdit(this.service, this.viewer, crate, this).open();
      }

      @Override
      protected void renderFooter() {
         this.set(this.footer(0), button(Material.LIME_CONCRETE, "create-crate"), click -> ask(this.viewer, "crate-id", this, input -> {
            String id = input.trim().toLowerCase(Locale.ROOT);
            if (!CrateService.validId(id)) {
               Messages.send(this.viewer, "crates.admin.bad-id");
            } else if (this.service.crates.containsKey(id)) {
               Messages.send(this.viewer, "crates.admin.exists", "id", id);
            } else {
               Crate crate = new Crate(id);
               if (!this.service.keys.containsKey(id)) {
                  this.service.keys.put(id, new CrateKey(id));
               }
               this.service.crates.put(id, crate);
               this.service.saveDefinitions();
               Messages.send(this.viewer, "crates.admin.created", "id", id);
            }
         }));
      }
   }

   static final class CrateEdit extends Menu {
      private final CrateService service;
      private final Crate crate;
      private final Menu parent;

      CrateEdit(CrateService service, Player viewer, Crate crate, Menu parent) {
         super(viewer, 6, Messages.get(viewer, "crates.admin.crate-title", "id", crate.id));
         this.service = service;
         this.crate = crate;
         this.parent = parent;
      }

      private void changed() {
         this.service.saveDefinitions();
         this.refresh();
      }

      @Override
      protected void render() {
         Crate c = this.crate;
         this.set(4, ItemBuilder.of(c.icon).modelData(c.modelData).name(c.name).lore(c.description).glow(c.enabled).build());
         this.set(10, button(Material.NAME_TAG, "crate-name", "!value", mini(c.name)), click -> ask(this.viewer, "name", this, input -> {
            c.name = input;
            this.service.saveDefinitions();
         }));
         this.set(11, button(Material.WRITABLE_BOOK, "crate-description", "count", String.valueOf(c.description.size())),
            click -> ask(this.viewer, "description", this, input -> {
               c.description = lines(input);
               this.service.saveDefinitions();
            }));
         this.set(12, button(c.icon, "crate-icon", "value", c.icon.name()), click -> {
            ItemStack hand = held(this.viewer);
            if (hand != null) {
               c.icon = hand.getType();
               c.modelData = hand.hasItemMeta() && hand.getItemMeta().hasCustomModelData() ? hand.getItemMeta().getCustomModelData() : 0;
               this.changed();
            }
         });
         this.set(13, button(c.enabled ? Material.LIME_DYE : Material.GRAY_DYE, "crate-enabled", "state", onOff(c.enabled)), click -> {
            c.enabled = !c.enabled;
            this.changed();
         });
         this.set(14, button(Material.TRIPWIRE_HOOK, "crate-key", "value", c.keyId), click -> {
            List<String> ids = new ArrayList<>(this.service.keys.keySet());
            if (!ids.isEmpty()) {
               int at = ids.indexOf(c.keyId);
               c.keyId = ids.get((at + (click.right() ? ids.size() - 1 : 1)) % ids.size());
               this.changed();
            }
         });
         this.set(15, button(Material.IRON_BARS, "crate-permission", "value", c.permission.isEmpty() ? "-" : c.permission),
            click -> ask(this.viewer, "permission", this, input -> {
               c.permission = "none".equalsIgnoreCase(input.trim()) ? "" : input.trim();
               this.service.saveDefinitions();
            }));
         this.set(16, button(Material.CLOCK, "crate-animation", "value", c.animation.name()), click -> {
            c.animation = c.animation.next();
            this.changed();
         });

         this.set(19, button(Material.COMPARATOR, "crate-duration", "value", trim(c.duration)), click -> {
            double step = click.shift() ? 2.0 : 0.5;
            c.duration = Math.max(0.5, Math.min(30.0, c.duration + (click.right() ? -step : step)));
            this.changed();
         });
         this.set(20, button(Material.NOTE_BLOCK, "crate-tick-sound", "value", c.tickSound.isEmpty() ? "-" : c.tickSound),
            click -> ask(this.viewer, "sound", this, input -> {
               c.tickSound = "none".equalsIgnoreCase(input.trim()) ? "" : input.trim().toLowerCase(Locale.ROOT);
               this.service.saveDefinitions();
            }));
         this.set(21, button(Material.JUKEBOX, "crate-win-sound", "value", c.winSound.isEmpty() ? "-" : c.winSound),
            click -> ask(this.viewer, "sound", this, input -> {
               c.winSound = "none".equalsIgnoreCase(input.trim()) ? "" : input.trim().toLowerCase(Locale.ROOT);
               this.service.saveDefinitions();
            }));
         this.set(22, button(Material.OAK_SIGN, "crate-hologram", "count", String.valueOf(c.hologram.size())),
            click -> ask(this.viewer, "hologram", this, input -> {
               c.hologram = lines(input);
               this.service.saveDefinitions();
            }));
         this.set(23, button(Material.BLAZE_POWDER, "crate-particle", "value", c.particle.isEmpty() ? "-" : c.particle),
            click -> ask(this.viewer, "particle", this, input -> {
               String value = "none".equalsIgnoreCase(input.trim()) ? "" : input.trim().toUpperCase(Locale.ROOT);
               if (!value.isEmpty() && CrateService.particle(value) == null) {
                  Messages.send(this.viewer, "crates.admin.bad-particle", "value", value);
                  return;
               }
               c.particle = value;
               this.service.saveDefinitions();
            }));
         this.set(24, button(Material.STONE_BUTTON, "crate-left-click", "value", c.leftClick.name()), click -> {
            c.leftClick = c.leftClick.next();
            this.changed();
         });
         this.set(25, button(Material.OAK_BUTTON, "crate-right-click", "value", c.rightClick.name()), click -> {
            c.rightClick = c.rightClick.next();
            this.changed();
         });

         this.set(29, button(Material.DIAMOND, "crate-rewards", "count", String.valueOf(c.rewards.size())),
            click -> new RewardList(this.service, this.viewer, c, this).open());
         this.set(30, button(Material.SPYGLASS, "crate-preview"), click -> new PlayerMenus.PreviewMenu(this.service, this.viewer, c, this).open());
         this.set(32, button(Material.LODESTONE, "crate-link"), click -> {
            Block target = CrateService.targetBlock(this.viewer);
            if (target == null || target.getType().isAir()) {
               Messages.send(this.viewer, "crates.admin.look-at-block");
            } else if (!this.service.link(target, c)) {
               Messages.send(this.viewer, "crates.admin.block-taken");
            } else {
               Messages.send(this.viewer, "crates.admin.linked", "location", Crate.Spot.of(target).toString());
               this.refresh();
            }
         });
         this.set(33, button(Material.COMPASS, "crate-locations", "count", String.valueOf(c.locations.size())),
            click -> new LocationList(this.service, this.viewer, c, this).open());

         this.set(45, Gui.back(), click -> PlayerMenus.back(this.viewer, this.parent));
         this.set(53, button(Material.BARRIER, "crate-delete"), click -> ConfirmMenu.open(this.viewer, button(Material.BARRIER, "crate-delete"), () -> {
            for (Crate.Spot spot : new ArrayList<>(c.locations)) {
               this.service.unlink(c, spot);
            }
            this.service.crates.remove(c.id, c);
            this.service.saveDefinitions();
            Messages.send(this.viewer, "crates.admin.deleted", "id", c.id);
            PlayerMenus.back(this.viewer, this.parent);
         }, this::open));
         this.fillEmpty(Gui.filler());
      }
   }

   static final class LocationList extends PagedMenu<Crate.Spot> {
      private final CrateService service;
      private final Crate crate;

      LocationList(CrateService service, Player viewer, Crate crate, Menu parent) {
         super(viewer, 4, Messages.get(viewer, "crates.admin.locations-title", "id", crate.id), parent);
         this.service = service;
         this.crate = crate;
      }

      @Override
      protected List<Crate.Spot> entries() {
         return new ArrayList<>(this.crate.locations);
      }

      @Override
      protected ItemStack icon(Crate.Spot spot) {
         return ItemBuilder.of(Material.LODESTONE).name("<yellow><location>", "location", spot.toString())
            .lore(Messages.rawList("crates.admin.location-entry")).build();
      }

      @Override
      protected void onEntryClick(Crate.Spot spot, Click click) {
         if (click.right()) {
            this.service.unlink(this.crate, spot);
            Messages.send(this.viewer, "crates.admin.unlinked");
            this.refresh();
            return;
         }
         World world = Bukkit.getWorld(spot.world());
         if (world == null) {
            Messages.send(this.viewer, "crates.admin.world-missing", "world", spot.world());
            return;
         }
         this.viewer.teleport(spot.center().add(0.0, 1.0, 0.0));
         this.close();
      }
   }

   // ---------------------------------------------------------------- rewards

   static final class RewardList extends PagedMenu<CrateReward> {
      private final CrateService service;
      private final Crate crate;

      RewardList(CrateService service, Player viewer, Crate crate, Menu parent) {
         super(viewer, 6, Messages.get(viewer, "crates.admin.rewards-title", "id", crate.id), parent);
         this.service = service;
         this.crate = crate;
      }

      @Override
      protected List<CrateReward> entries() {
         return this.crate.sortedRewards();
      }

      @Override
      protected ItemStack icon(CrateReward reward) {
         List<String> extra = new ArrayList<>();
         extra.add("");
         extra.addAll(Messages.rawList("crates.admin.reward-entry").stream()
            .map(line -> line.replace("<id>", reward.id).replace("<weight>", trim(reward.weight))
               .replace("<chance>", PlayerMenus.percent(this.crate.chance(reward))).replace("<commands>", String.valueOf(reward.commands.size())))
            .toList());
         return reward.icon(extra.toArray(new String[0]));
      }

      @Override
      protected void onEntryClick(CrateReward reward, Click click) {
         new RewardEdit(this.service, this.viewer, this.crate, reward, this).open();
      }

      private String nextId() {
         int n = this.crate.rewards.size() + 1;
         while (this.crate.rewards.containsKey("r" + n)) {
            n++;
         }
         return "r" + n;
      }

      @Override
      protected void renderFooter() {
         this.set(this.footer(0), button(Material.LIME_CONCRETE, "reward-add-hand"), click -> {
            ItemStack hand = held(this.viewer);
            if (hand != null) {
               CrateReward reward = new CrateReward(this.nextId());
               reward.item = hand;
               this.crate.rewards.put(reward.id, reward);
               this.service.saveDefinitions();
               new RewardEdit(this.service, this.viewer, this.crate, reward, this).open();
            }
         });
         this.set(this.footer(1), button(Material.COMMAND_BLOCK, "reward-add-command"), click -> ask(this.viewer, "command", this, input -> {
            CrateReward reward = new CrateReward(this.nextId());
            reward.item = new ItemStack(Material.PAPER);
            reward.name = "<white>" + input.replaceFirst("^/", "");
            reward.giveItem = false;
            reward.commands.add(input.replaceFirst("^/", ""));
            this.crate.rewards.put(reward.id, reward);
            this.service.saveDefinitions();
         }));
      }
   }

   static final class RewardEdit extends Menu {
      private final CrateService service;
      private final Crate crate;
      private final CrateReward reward;
      private final Menu parent;

      RewardEdit(CrateService service, Player viewer, Crate crate, CrateReward reward, Menu parent) {
         super(viewer, 4, Messages.get(viewer, "crates.admin.reward-title", "id", reward.id));
         this.service = service;
         this.crate = crate;
         this.reward = reward;
         this.parent = parent;
      }

      private void changed() {
         this.service.saveDefinitions();
         this.refresh();
      }

      @Override
      protected void render() {
         CrateReward r = this.reward;
         this.set(4, r.icon("", Messages.raw("crates.preview.chance").replace("<chance>", PlayerMenus.percent(this.crate.chance(r)))));
         this.set(10, button(r.item.getType(), "reward-item"), click -> {
            ItemStack hand = held(this.viewer);
            if (hand != null) {
               r.item = hand;
               this.changed();
            }
         });
         this.set(11, button(Material.NAME_TAG, "reward-name", "!value", r.name == null ? "-" : mini(r.name)), click -> ask(this.viewer, "name", this, input -> {
            r.name = "none".equalsIgnoreCase(input.trim()) ? null : input;
            this.service.saveDefinitions();
         }));
         this.set(12, button(Material.WRITABLE_BOOK, "reward-description", "count", String.valueOf(r.description.size())),
            click -> ask(this.viewer, "description", this, input -> {
               r.description = lines(input);
               this.service.saveDefinitions();
            }));
         this.set(13, ItemBuilder.of(r.rarity.pane()).name(Messages.raw("crates.admin.reward-rarity.name"), "!value", r.rarity.tag())
            .lore(Messages.rawList("crates.admin.reward-rarity.lore")).build(), click -> {
            Rarity[] all = Rarity.values();
            r.rarity = all[(r.rarity.ordinal() + (click.right() ? all.length - 1 : 1)) % all.length];
            this.changed();
         });
         this.set(14, button(Material.ANVIL, "reward-weight", "value", trim(r.weight), "chance", PlayerMenus.percent(this.crate.chance(r))), click -> {
            if (click.shift()) {
               ask(this.viewer, "weight", this, input -> {
                  Double value = number(this.viewer, input, 0.0, 1_000_000.0);
                  if (value != null) {
                     r.weight = value;
                     this.service.saveDefinitions();
                  }
               });
               return;
            }
            r.weight = Math.max(0.0, r.weight + (click.right() ? -1.0 : 1.0));
            this.changed();
         });
         this.set(15, button(Material.HOPPER, "reward-amount", "value", String.valueOf(r.item.getAmount())), click -> {
            int step = click.shift() ? 8 : 1;
            r.item.setAmount(Math.max(1, Math.min(r.item.getMaxStackSize(), r.item.getAmount() + (click.right() ? -step : step))));
            this.changed();
         });
         this.set(16, button(Material.COMMAND_BLOCK, "reward-commands", "count", String.valueOf(r.commands.size()),
            "list", r.commands.isEmpty() ? "-" : String.join(" | ", r.commands)), click -> {
            if (click.right()) {
               if (!r.commands.isEmpty()) {
                  r.commands.remove(click.shift() ? 0 : r.commands.size() - 1);
                  if (click.shift()) {
                     r.commands.clear();
                  }
                  this.changed();
               }
               return;
            }
            ask(this.viewer, "command", this, input -> {
               r.commands.add(input.replaceFirst("^/", ""));
               this.service.saveDefinitions();
            });
         });
         this.set(20, button(r.giveItem ? Material.LIME_DYE : Material.GRAY_DYE, "reward-give-item", "state", onOff(r.giveItem)), click -> {
            r.giveItem = !r.giveItem;
            this.changed();
         });
         this.set(21, button(r.oncePerPlayer ? Material.LIME_DYE : Material.GRAY_DYE, "reward-once", "state", onOff(r.oncePerPlayer)), click -> {
            r.oncePerPlayer = !r.oncePerPlayer;
            this.changed();
         });
         String broadcast = r.broadcast == null ? Messages.raw("crates.admin.by-rarity") : onOff(r.broadcast);
         this.set(22, button(Material.BELL, "reward-broadcast", "state", broadcast), click -> {
            r.broadcast = r.broadcast == null ? Boolean.TRUE : r.broadcast ? Boolean.FALSE : null;
            this.changed();
         });
         this.set(27, Gui.back(), click -> PlayerMenus.back(this.viewer, this.parent));
         this.set(35, button(Material.BARRIER, "reward-delete"), click -> ConfirmMenu.open(this.viewer, r.icon(), () -> {
            this.crate.rewards.remove(r.id, r);
            this.service.saveDefinitions();
            PlayerMenus.back(this.viewer, this.parent);
         }, this::open));
         this.fillEmpty(Gui.filler());
      }
   }

   // ---------------------------------------------------------------- keys

   static final class KeyList extends PagedMenu<CrateKey> {
      private final CrateService service;

      KeyList(CrateService service, Player viewer, Menu parent) {
         super(viewer, 4, Messages.get(viewer, "crates.admin.keys-title"), parent);
         this.service = service;
      }

      @Override
      protected List<CrateKey> entries() {
         return new ArrayList<>(this.service.keys.values());
      }

      @Override
      protected ItemStack icon(CrateKey key) {
         return ItemBuilder.of(this.service.keyItem(key, 1))
            .lore(Messages.rawList("crates.admin.key-entry"), "id", key.id, "buy", key.buyable() ? CrateService.money(key.buyPrice) : "-",
               "sell", key.sellable() ? CrateService.money(key.sellPrice) : "-")
            .build();
      }

      @Override
      protected void onEntryClick(CrateKey key, Click click) {
         new KeyEdit(this.service, this.viewer, key, this).open();
      }

      @Override
      protected void renderFooter() {
         this.set(this.footer(0), button(Material.LIME_CONCRETE, "create-key"), click -> ask(this.viewer, "key-id", this, input -> {
            String id = input.trim().toLowerCase(Locale.ROOT);
            if (!CrateService.validId(id)) {
               Messages.send(this.viewer, "crates.admin.bad-id");
            } else if (this.service.keys.containsKey(id)) {
               Messages.send(this.viewer, "crates.admin.exists", "id", id);
            } else {
               this.service.keys.put(id, new CrateKey(id));
               this.service.saveDefinitions();
               Messages.send(this.viewer, "crates.admin.created", "id", id);
            }
         }));
      }
   }

   static final class KeyEdit extends Menu {
      private final CrateService service;
      private final CrateKey key;
      private final Menu parent;

      KeyEdit(CrateService service, Player viewer, CrateKey key, Menu parent) {
         super(viewer, 5, Messages.get(viewer, "crates.admin.key-title", "id", key.id));
         this.service = service;
         this.key = key;
         this.parent = parent;
      }

      private void changed() {
         this.service.saveDefinitions();
         this.refresh();
      }

      private void askNumber(String what, double min, double max, Consumer<Double> apply) {
         ask(this.viewer, what, this, input -> {
            Double value = number(this.viewer, input, min, max);
            if (value != null) {
               apply.accept(value);
               this.service.saveDefinitions();
            }
         });
      }

      @Override
      protected void render() {
         CrateKey k = this.key;
         this.set(4, this.service.keyItem(k, 1));
         this.set(10, button(Material.NAME_TAG, "key-name", "!value", mini(k.name)), click -> ask(this.viewer, "name", this, input -> {
            k.name = input;
            this.service.saveDefinitions();
         }));
         this.set(11, button(Material.WRITABLE_BOOK, "key-lore", "count", String.valueOf(k.lore.size())), click -> ask(this.viewer, "description", this, input -> {
            k.lore = lines(input);
            this.service.saveDefinitions();
         }));
         this.set(12, button(k.material, "key-material", "value", k.material.name(), "model", String.valueOf(k.modelData)), click -> {
            ItemStack hand = held(this.viewer);
            if (hand != null) {
               k.material = hand.getType();
               k.modelData = hand.hasItemMeta() && hand.getItemMeta().hasCustomModelData() ? hand.getItemMeta().getCustomModelData() : 0;
               this.changed();
            }
         });
         this.set(13, button(Material.EXPERIENCE_BOTTLE, "key-glow", "state", onOff(k.glow)), click -> {
            k.glow = !k.glow;
            this.changed();
         });
         this.set(14, button(Material.CHEST, "key-give-self"), click -> {
            this.service.giveKeys(this.viewer, k, click.shift() ? 16 : 1, this.viewer.getName());
            this.refresh();
         });
         this.set(16, button(Material.WRITABLE_BOOK, "key-log"), click -> new LogMenu(this.service, this.viewer, k.id, null, this).open());

         this.set(19, button(k.buyEnabled ? Material.LIME_DYE : Material.GRAY_DYE, "key-buy-toggle", "state", onOff(k.buyEnabled)), click -> {
            k.buyEnabled = !k.buyEnabled;
            this.changed();
         });
         this.set(20, button(Material.EMERALD, "key-buy-price", "value", CrateService.money(k.buyPrice)),
            click -> this.askNumber("price", 0.0, 1_000_000_000.0, value -> k.buyPrice = value));
         StringBuilder bundles = new StringBuilder();
         for (CrateKey.Bundle bundle : k.bundles) {
            bundles.append(bundles.isEmpty() ? "" : ", ").append(bundle.amount()).append(" = ").append(CrateService.money(bundle.price()));
         }
         this.set(21, button(Material.BUNDLE, "key-bundles", "value", bundles.isEmpty() ? "-" : bundles.toString()),
            click -> ask(this.viewer, "bundles", this, input -> {
               List<CrateKey.Bundle> parsed = parseBundles(input);
               if (parsed == null) {
                  Messages.send(this.viewer, "crates.admin.bad-bundles");
                  return;
               }
               k.bundles = parsed;
               this.service.saveDefinitions();
            }));

         this.set(23, button(k.sellEnabled ? Material.LIME_DYE : Material.GRAY_DYE, "key-sell-toggle", "state", onOff(k.sellEnabled)), click -> {
            k.sellEnabled = !k.sellEnabled;
            this.changed();
         });
         this.set(24, button(Material.GOLD_NUGGET, "key-sell-price", "value", CrateService.money(k.sellPrice)),
            click -> this.askNumber("price", 0.0, 1_000_000_000.0, value -> k.sellPrice = value));
         this.set(25, button(Material.HOPPER, "key-max-sale", "value", String.valueOf(k.maxPerSale)),
            click -> this.askNumber("max-sale", 1, 100_000, value -> k.maxPerSale = value.intValue()));
         this.set(26, button(Material.CLOCK, "key-max-day", "value", k.maxPerDay <= 0 ? "-" : String.valueOf(k.maxPerDay)),
            click -> this.askNumber("max-day", 0, 1_000_000, value -> k.maxPerDay = value.intValue()));

         this.set(36, Gui.back(), click -> PlayerMenus.back(this.viewer, this.parent));
         this.set(44, button(Material.BARRIER, "key-delete"), click -> {
            for (Crate crate : this.service.crates.values()) {
               if (crate.keyId.equals(k.id)) {
                  Messages.send(this.viewer, "crates.admin.key-in-use", "crate", crate.id);
                  return;
               }
            }
            ConfirmMenu.open(this.viewer, this.service.keyItem(k, 1), () -> {
               this.service.keys.remove(k.id, k);
               this.service.saveDefinitions();
               Messages.send(this.viewer, "crates.admin.deleted", "id", k.id);
               PlayerMenus.back(this.viewer, this.parent);
            }, this::open);
         });
         this.fillEmpty(Gui.filler());
      }
   }

   /** "10:9000, 25:20000" to bundles. Null when anything is wrong. "none" clears. */
   static List<CrateKey.Bundle> parseBundles(String input) {
      List<CrateKey.Bundle> out = new ArrayList<>();
      if ("none".equalsIgnoreCase(input.trim())) {
         return out;
      }
      for (String part : input.split(",")) {
         String[] pair = part.trim().split("[:=]");
         if (pair.length != 2) {
            return null;
         }
         try {
            int amount = Integer.parseInt(pair[0].trim());
            double price = Double.parseDouble(pair[1].trim());
            if (amount < 1 || amount > 10_000 || !Double.isFinite(price) || price < 0) {
               return null;
            }
            out.add(new CrateKey.Bundle(amount, price));
         } catch (NumberFormatException e) {
            return null;
         }
      }
      return out;
   }

   // ---------------------------------------------------------------- transaction log

   static final class LogMenu extends PagedMenu<CrateData.Transaction> {
      private final CrateService service;
      private final String keyFilter;
      private final UUID playerFilter;

      LogMenu(CrateService service, Player viewer, String keyFilter, UUID playerFilter, Menu parent) {
         super(viewer, 6, Messages.get(viewer, "crates.admin.log-title"), parent);
         this.service = service;
         this.keyFilter = keyFilter;
         this.playerFilter = playerFilter;
      }

      @Override
      protected List<CrateData.Transaction> entries() {
         return this.service.data.transactions().stream()
            .filter(t -> this.keyFilter == null || this.keyFilter.equals(t.key()))
            .filter(t -> this.playerFilter == null || this.playerFilter.equals(t.player()))
            .toList();
      }

      @Override
      protected ItemStack icon(CrateData.Transaction t) {
         Material icon = switch (t.type()) {
            case "BUY" -> Material.EMERALD;
            case "SELL" -> Material.GOLD_NUGGET;
            case "OPEN" -> Material.CHEST;
            case "GIVE" -> Material.LIME_DYE;
            case "TAKE" -> Material.RED_DYE;
            default -> Material.PAPER;
         };
         return ItemBuilder.of(icon).name("<yellow><type> <gray>- <white><player>", "type", t.type(), "player", t.playerName())
            .lore(Messages.rawList("crates.admin.log-entry"), "key", t.key(), "amount", String.valueOf(t.amount()),
               "money", t.money() == 0 ? "-" : CrateService.money(t.money()), "by", t.by() == null ? "-" : t.by(),
               "time", PlayerMenus.DATE.format(Instant.ofEpochMilli(t.time())))
            .build();
      }

      @Override
      protected void onEntryClick(CrateData.Transaction t, Click click) {
      }
   }

   // ---------------------------------------------------------------- players

   static final class PlayerList extends PagedMenu<Player> {
      private final CrateService service;

      PlayerList(CrateService service, Player viewer, Menu parent) {
         super(viewer, 6, Messages.get(viewer, "crates.admin.players-title"), parent);
         this.service = service;
      }

      @Override
      protected List<Player> entries() {
         List<Player> list = new ArrayList<>(Bukkit.getOnlinePlayers());
         list.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
         return list;
      }

      @Override
      protected ItemStack icon(Player player) {
         return ItemBuilder.of(Material.PLAYER_HEAD).skull(player).name("<yellow><player>", "player", player.getName())
            .lore(Messages.rawList("crates.admin.player-entry")).build();
      }

      @Override
      protected void onEntryClick(Player player, Click click) {
         new PlayerEdit(this.service, this.viewer, player.getUniqueId(), player.getName(), this).open();
      }

      @Override
      protected void renderFooter() {
         this.set(this.footer(0), button(Material.OAK_SIGN, "player-search"), click -> ChatPrompt.ask(this.viewer, "crates.admin.prompt", PROMPT_SECONDS, input -> {
            OfflinePlayer found = findPlayer(this.service, input.trim());
            if (found == null) {
               Messages.send(this.viewer, "crates.admin.player-unknown", "player", input.trim());
               this.open();
            } else {
               String name = found.getName() != null ? found.getName() : input.trim();
               new PlayerEdit(this.service, this.viewer, found.getUniqueId(), name, this).open();
            }
         }, "what", Messages.raw("crates.admin.what.player")));
      }
   }

   /** A player by name: online, known to crate data, or cached by the server. Null if never seen. */
   static OfflinePlayer findPlayer(CrateService service, String name) {
      Player online = Bukkit.getPlayerExact(name);
      if (online != null) {
         return online;
      }
      for (Map.Entry<UUID, CrateData.PlayerData> entry : service.data.players().entrySet()) {
         if (name.equalsIgnoreCase(entry.getValue().name)) {
            return Bukkit.getOfflinePlayer(entry.getKey());
         }
      }
      return Bukkit.getOfflinePlayerIfCached(name);
   }

   static final class PlayerEdit extends Menu {
      private static final int[] KEY_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
      private final CrateService service;
      private final UUID target;
      private final String name;
      private final Menu parent;

      PlayerEdit(CrateService service, Player viewer, UUID target, String name, Menu parent) {
         super(viewer, 5, Messages.get(viewer, "crates.admin.player-title", "player", name));
         this.service = service;
         this.target = target;
         this.name = name;
         this.parent = parent;
      }

      @Override
      protected void render() {
         OfflinePlayer offline = Bukkit.getOfflinePlayer(this.target);
         Player online = offline.getPlayer();
         CrateData.PlayerData data = this.service.data.existing(this.target);
         this.set(4, ItemBuilder.of(Material.PLAYER_HEAD).skull(offline).name("<yellow><player>", "player", this.name)
            .lore(Messages.rawList("crates.admin.player-summary"), "opened", String.valueOf(data == null ? 0 : data.opened),
               "unclaimed", String.valueOf(data == null ? 0 : data.unclaimed.size()), "online", onOff(online != null)).build());
         List<CrateKey> keys = new ArrayList<>(this.service.keys.values());
         for (int i = 0; i < keys.size() && i < KEY_SLOTS.length; i++) {
            CrateKey key = keys.get(i);
            int stored = data == null ? 0 : data.keys(key.id);
            int carried = online == null ? 0 : this.service.carriedKeys(online, key.id);
            this.set(KEY_SLOTS[i], ItemBuilder.of(this.service.keyItem(key, 1)).amount(Math.max(1, Math.min(64, stored + carried)))
               .lore(Messages.rawList("crates.admin.player-key"), "stored", String.valueOf(stored),
                  "carried", online == null ? "?" : String.valueOf(carried)).build(), click -> {
               int amount = click.shift() ? 10 : 1;
               if (click.right()) {
                  int taken = this.service.takeKeys(offline, key, amount, this.viewer.getName());
                  Messages.send(this.viewer, "crates.admin.took", "amount", String.valueOf(taken), "!key", mini(key.name), "player", this.name);
               } else {
                  this.service.giveKeys(offline, key, amount, this.viewer.getName());
                  Messages.send(this.viewer, "crates.admin.gave", "amount", String.valueOf(amount), "!key", mini(key.name), "player", this.name);
               }
               this.refresh();
            });
         }
         this.set(37, button(Material.BOOK, "player-history"),
            click -> new PlayerMenus.HistoryMenu(this.service, this.viewer, this.target, this.name, this).open());
         this.set(38, button(Material.WRITABLE_BOOK, "player-log"), click -> new LogMenu(this.service, this.viewer, null, this.target, this).open());
         this.set(40, button(Material.MILK_BUCKET, "player-reset-wins", "count", String.valueOf(data == null ? 0 : data.won.size())), click -> {
            CrateData.PlayerData current = this.service.data.existing(this.target);
            if (current != null && !current.won.isEmpty()) {
               current.won.clear();
               this.service.data.save();
               Messages.send(this.viewer, "crates.admin.wins-reset", "player", this.name);
            }
            this.refresh();
         });
         this.set(36, Gui.back(), click -> PlayerMenus.back(this.viewer, this.parent));
         this.fillEmpty(Gui.filler());
      }
   }
}
