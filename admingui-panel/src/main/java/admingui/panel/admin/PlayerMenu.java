package admingui.panel.admin;

import admingui.panel.gui.ChatPrompt;
import admingui.panel.gui.ConfirmMenu;
import admingui.panel.gui.Gui;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.text.Messages;
import java.util.function.Consumer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Everything you can do to one player. */
public final class PlayerMenu extends Menu {
   private final Menu parent;
   private final Player target;

   public PlayerMenu(Player viewer, Menu parent, Player target) {
      super(viewer, 5, Messages.get(viewer, "tools.menu.player", "player", target.getName()));
      this.parent = parent;
      this.target = target;
   }

   private void tool(int slot, String tool, ItemStack icon, Consumer<Click> action) {
      if (Tools.can(this.viewer, tool)) {
         this.set(slot, icon, click -> {
            if (!this.target.isOnline()) {
               Messages.send(this.viewer, "player-offline");
               this.parent.open();
               return;
            }
            action.accept(click);
         });
      }
   }

   private void confirm(String question, Material icon, Runnable action) {
      ConfirmMenu.open(this.viewer, ItemBuilder.of(icon).name("&c" + question).build(), () -> {
         if (this.target.isOnline()) {
            action.run();
         }
      }, this::open);
   }

   @Override
   protected void render() {
      Player p = this.viewer;
      Player t = this.target;
      String name = t.getName();
      this.set(4, ItemBuilder.of(Material.PLAYER_HEAD).skull(t).name("&b&l" + name)
         .lore("&7Health: &f" + Math.round(t.getHealth()) + "  &7Food: &f" + t.getFoodLevel())
         .lore("&7Level: &f" + t.getLevel() + "  &7Mode: &f" + Tools.modeName(t.getGameMode()))
         .lore("&7Location: &f" + t.getWorld().getName() + " " + t.getLocation().getBlockX() + ", " + t.getLocation().getBlockY() + ", " + t.getLocation().getBlockZ())
         .lore("&7Fly: " + (t.getAllowFlight() ? "&aon" : "&coff") + "  &7God: " + (Tools.god(t) ? "&aon" : "&coff")
            + "  &7Muted: " + (Tools.muted(t.getUniqueId()) ? "&cyes" : "&ano"))
         .lore("&7OP: " + (t.isOp() ? "&ayes" : "&7no")).build());

      this.tool(10, "tp", ItemBuilder.of(Material.ENDER_PEARL).name("&dTeleport to " + name).build(), c -> {
         this.close();
         p.teleport(t);
      });
      this.tool(11, "tptome", ItemBuilder.of(Material.ENDER_EYE).name("&dBring " + name + " here").build(), c -> {
         this.close();
         t.teleport(p);
         Tools.ok(p, name + " was teleported to you.");
      });
      this.tool(12, "showinv", ItemBuilder.of(Material.CHEST).name("&6Open inventory").lore("&7You can edit it").build(), c -> p.openInventory(t.getInventory()));
      this.tool(13, "enderchest", ItemBuilder.of(Material.ENDER_CHEST).name("&5Open ender chest").build(), c -> p.openInventory(t.getEnderChest()));
      this.tool(14, "heal", ItemBuilder.of(Material.GOLDEN_APPLE).name("&cHeal").build(), c -> {
         Tools.heal(t);
         Tools.ok(p, name + " was healed.");
         this.refresh();
      });
      this.tool(15, "fly", ItemBuilder.of(Material.FEATHER).name("&fFly: " + (t.getAllowFlight() ? "&aON" : "&cOFF")).build(), c -> {
         Tools.toggleFly(t);
         this.refresh();
      });
      this.tool(16, "god", ItemBuilder.of(Material.TOTEM_OF_UNDYING).name("&eGod: " + (Tools.god(t) ? "&aON" : "&cOFF")).build(), c -> {
         Tools.toggleGod(t);
         this.refresh();
      });

      this.tool(19, "gamemode", ItemBuilder.of(Material.GRASS_BLOCK).name("&aGamemode: &f" + Tools.modeName(t.getGameMode()))
         .lore("&eClick for &f" + Tools.modeName(Tools.nextMode(t.getGameMode()))).build(), c -> {
         t.setGameMode(Tools.nextMode(t.getGameMode()));
         this.refresh();
      });
      this.tool(20, "effects", ItemBuilder.of(Material.POTION).name("&dPotion effects").build(), c -> new EffectsMenu(p, this, t).open());
      this.tool(21, "exp", ItemBuilder.of(Material.EXPERIENCE_BOTTLE).name("&aExperience: &f" + t.getLevel() + " levels")
         .lore("&eLeft: +1 level  &eRight: -1 level").lore("&eShift+Left: +10  &eShift+Right: reset").build(), c -> {
         int level = c.shift() && c.right() ? 0 : Math.max(0, t.getLevel() + (c.right() ? -1 : 1) * (c.shift() ? 10 : 1));
         t.setLevel(level);
         t.setExp(0f);
         this.refresh();
      });
      this.tool(22, "cleararrows", ItemBuilder.of(Material.ARROW).name("&7Remove stuck arrows").build(), c -> {
         t.setArrowsInBody(0);
         Tools.ok(p, "Arrows removed from " + name + ".");
      });
      this.tool(23, "mute", ItemBuilder.of(Tools.muted(t.getUniqueId()) ? Material.LIME_DYE : Material.GRAY_DYE)
         .name(Tools.muted(t.getUniqueId()) ? "&aUnmute" : "&6Mute")
         .lore(Tools.muted(t.getUniqueId()) ? "&7Let them talk again" : "&eLeft: 10 minutes  &eRight: 1 hour").lore(Tools.muted(t.getUniqueId()) ? "" : "&eShift: until unmuted").build(), c -> {
         if (Tools.muted(t.getUniqueId())) {
            Tools.unmute(t.getUniqueId());
            Messages.send(t, "tools.unmuted");
            Tools.ok(p, name + " can talk again.");
         } else {
            long minutes = c.shift() ? 0 : c.right() ? 60 : 10;
            Tools.mute(t.getUniqueId(), minutes);
            Messages.send(t, minutes == 0 ? "tools.muted-forever" : "tools.muted", "minutes", String.valueOf(minutes));
            Tools.ok(p, name + " is muted" + (minutes == 0 ? "." : " for " + minutes + " minutes."));
         }
         this.refresh();
      });
      if (p.isOp()) {
         this.tool(24, "op", ItemBuilder.of(t.isOp() ? Material.REDSTONE_TORCH : Material.TORCH).name(t.isOp() ? "&cRemove OP" : "&aMake OP").build(),
            c -> this.confirm(t.isOp() ? "Remove OP from " + name + "?" : "Make " + name + " an operator?", Material.TORCH, () -> {
               t.setOp(!t.isOp());
               Tools.ok(p, name + (t.isOp() ? " is now an operator." : " is no longer an operator."));
            }));
      }
      this.tool(25, "clearinv", ItemBuilder.of(Material.LAVA_BUCKET).name("&4Clear inventory").build(),
         c -> this.confirm("Clear " + name + "'s inventory?", Material.LAVA_BUCKET, () -> {
            t.getInventory().clear();
            Tools.ok(p, name + "'s inventory was cleared.");
         }));

      this.tool(29, "kill", ItemBuilder.of(Material.WITHER_SKELETON_SKULL).name("&4Kill").build(),
         c -> this.confirm("Kill " + name + "?", Material.WITHER_SKELETON_SKULL, () -> {
            boolean wasGod = Tools.god(t);
            if (wasGod) {
               Tools.toggleGod(t);
            }
            t.setHealth(0.0);
         }));
      this.tool(31, "kick", ItemBuilder.of(Material.IRON_BOOTS).name("&cKick").lore("&7You'll be asked for a reason").build(),
         c -> ChatPrompt.ask(p, "tools.prompt.kick-reason", 60, reason -> {
            if (t.isOnline()) {
               AdminCommands.kick(p, t, reason);
            }
         }, "player", name));
      this.tool(33, "ban", ItemBuilder.of(Material.BARRIER).name("&4Ban").lore("&7You'll be asked for a reason").build(),
         c -> ChatPrompt.ask(p, "tools.prompt.ban-reason", 60, reason -> AdminCommands.ban(p, t, reason, null), "player", name));

      this.set(40, Gui.back(), c -> this.parent.open());
      this.fillEmpty(Gui.filler());
   }
}
