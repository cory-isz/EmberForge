package admingui.panel.admin;

import admingui.panel.extras.MainMenuInjector;
import admingui.panel.gui.ConfirmMenu;
import admingui.panel.gui.Gui;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.text.Messages;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * The admin panel ({@code /panel}): every tool one click away, in labeled rows (Manage, Yourself, Quick tools,
 * Features). Buttons a player can't use are hidden, and so is the label of a row with nothing in it.
 */
public final class AdminMenu extends Menu {
   // Panel buttons for name colors, ranks, login, RTP, kits and lobby (filled in by MainMenuInjector)
   public static final int SLOT_RANKS = 15;
   public static final int SLOT_NAME_COLOR = 37;
   public static final int SLOT_AUTH = 38;
   public static final int SLOT_KITS = 39;
   public static final int SLOT_RTP = 40;
   public static final int SLOT_LOBBY = 41;

   public AdminMenu(Player viewer) {
      super(viewer, 6, Messages.get(viewer, "tools.menu.title"));
   }

   private void tool(int slot, String tool, ItemStack icon, java.util.function.Consumer<Click> action) {
      if (Tools.can(this.viewer, tool)) {
         this.set(slot, icon, click -> {
            if (!admingui.panel.suite.StaffModeLock.blockTool(this.viewer, tool)) {
               action.accept(click);
            }
         });
      }
   }

   /** Puts a row label at {@code slot} (column 1) when that row shows at least one button. */
   private void label(int slot, Material pane, String name, String... lore) {
      for (int column = 1; column < 8; column++) {
         ItemStack item = this.getInventory().getItem(slot + column);
         if (item != null && !item.getType().isAir()) {
            ItemBuilder label = ItemBuilder.of(pane).name(name);
            for (String line : lore) {
               label.lore(line);
            }
            this.set(slot, label.build());
            return;
         }
      }
   }

   private static String onOff(boolean on) {
      return on ? "&aON" : "&cOFF";
   }

   @Override
   protected void render() {
      Player p = this.viewer;
      this.set(4, ItemBuilder.of(Material.NETHER_STAR).name("&6&lAdmin GUI Panel")
         .lore("&7Online: &f" + Bukkit.getOnlinePlayers().size() + "&7/&f" + Bukkit.getMaxPlayers())
         .lore("&7TPS: &f" + Tools.tps(false))
         .lore("&7Worlds: &f" + Bukkit.getWorlds().size()).build());

      // Manage (row 2)
      this.tool(10, "players", ItemBuilder.of(Material.PLAYER_HEAD).name("&b&lPlayers").lore("&7Manage online players").lore("&eClick to open").build(),
         c -> new PlayersMenu(p, this).open());
      this.tool(11, "worlds", ItemBuilder.of(Material.FILLED_MAP).name("&a&lWorlds").lore("&7Teleport between worlds").lore("&eClick to open").build(),
         c -> new WorldsMenu(p, this).open());
      this.tool(12, "server", ItemBuilder.of(Material.COMMAND_BLOCK).name("&c&lServer").lore("&7Save, whitelist, broadcast, stop").lore("&eClick to open").build(),
         c -> new ServerMenu(p, this).open());
      this.tool(13, "gamerules", ItemBuilder.of(Material.WRITABLE_BOOK).name("&e&lGamerules").lore("&7Toggle rules for this world").lore("&eClick to open").build(),
         c -> new GameRulesMenu(p, this, p.getWorld()).open());
      this.tool(14, "timeweather", ItemBuilder.of(Material.CLOCK).name("&6&lTime & Weather").lore("&7Day, night, rain, thunder").lore("&eClick to open").build(),
         c -> new TimeWeatherMenu(p, this).open());
      this.tool(22, "effects", ItemBuilder.of(Material.POTION).name("&d&lEffects").lore("&7Give yourself potion effects").lore("&eClick to open").build(),
         c -> new EffectsMenu(p, this, p).open());
      this.tool(30, "mobspawn", ItemBuilder.of(Material.ZOMBIE_SPAWN_EGG).name("&2&lSpawn Mobs").lore("&7Spawn mobs where you stand").lore("&eClick to open").build(),
         c -> new MobMenu(p, this).open());

      // Yourself (row 3)
      this.tool(19, "fly", ItemBuilder.of(Material.FEATHER).name("&f&lFly " + onOff(p.getAllowFlight())).lore("&eClick to toggle").glow(p.getAllowFlight()).build(), c -> {
         Tools.toggleFly(p);
         this.refresh();
      });
      this.tool(20, "god", ItemBuilder.of(Material.TOTEM_OF_UNDYING).name("&e&lGod " + onOff(Tools.god(p))).lore("&7No damage, no hunger, mobs ignore you").lore("&eClick to toggle")
         .glow(Tools.god(p)).build(), c -> {
         Tools.toggleGod(p);
         this.refresh();
      });
      this.tool(21, "heal", ItemBuilder.of(Material.GOLDEN_APPLE).name("&c&lHeal").lore("&7Full health and hunger, no fire").lore("&eClick to heal").build(), c -> {
         Tools.heal(p);
         Tools.ok(p, "Healed.");
      });
      this.tool(23, "gamemode", ItemBuilder.of(Material.GRASS_BLOCK).name("&a&lGamemode: &f" + Tools.modeName(p.getGameMode()))
         .lore("&eClick for &f" + Tools.modeName(Tools.nextMode(p.getGameMode()))).build(), c -> {
         p.setGameMode(Tools.nextMode(p.getGameMode()));
         this.refresh();
      });
      boolean flying = p.isFlying();
      int speed = Tools.speedLevel(flying ? p.getFlySpeed() : p.getWalkSpeed());
      this.tool(24, "speed", ItemBuilder.of(Material.SUGAR).name("&b&l" + (flying ? "Fly" : "Walk") + " speed: &f" + speed)
         .lore("&eLeft: faster  &eRight: slower").lore("&eShift: reset").build(), c -> {
         int level = c.shift() ? (flying ? 1 : 2) : Math.max(1, Math.min(10, speed + (c.right() ? -1 : 1)));
         if (flying) {
            p.setFlySpeed(Tools.speedValue(level));
         } else {
            p.setWalkSpeed(Tools.speedValue(level));
         }
         this.refresh();
      });
      this.tool(25, "repair", ItemBuilder.of(Material.ANVIL).name("&7&lRepair").lore("&eLeft: item in hand").lore("&eRight: whole inventory").build(), c -> {
         int fixed = AdminCommands.repair(p, c.right());
         Tools.ok(p, "Repaired " + fixed + " item" + (fixed == 1 ? "" : "s") + ".");
      });
      this.tool(42, "top", ItemBuilder.of(Material.LADDER).name("&6&lGo to Top").lore("&7Teleport to the highest block above you").build(), c -> {
         this.close();
         AdminCommands.top(p);
      });

      // Quick tools (row 4); Features (row 5) are added by MainMenuInjector, plus Go to Top
      this.tool(28, "workbench", ItemBuilder.of(Material.CRAFTING_TABLE).name("&6&lCrafting Table").build(),
         c -> p.openWorkbench(null, true));
      this.tool(29, "enderchest", ItemBuilder.of(Material.ENDER_CHEST).name("&5&lEnder Chest").build(), c -> p.openInventory(p.getEnderChest()));
      this.tool(32, "clearchat", ItemBuilder.of(Material.PAPER).name("&f&lClear Chat").lore("&7Clears chat for everyone").build(), c -> {
         AdminCommands.clearChat(p.getName());
      });
      this.tool(33, "kickall", ItemBuilder.of(Material.IRON_BOOTS).name("&c&lKick Everyone").lore("&7Kicks every player except staff").build(),
         c -> ConfirmMenu.open(p, ItemBuilder.of(Material.IRON_BOOTS).name("&cKick everyone?").build(), () -> AdminCommands.kickAll(p, "Kicked by staff"), this::open));
      this.tool(31, "cleararrows", ItemBuilder.of(Material.ARROW).name("&7&lClear Arrows").lore("&7Removes arrows stuck in you").build(), c -> {
         p.setArrowsInBody(0);
         Tools.ok(p, "Arrows removed.");
      });
      this.tool(34, "clearinv", ItemBuilder.of(Material.LAVA_BUCKET).name("&4&lClear My Inventory").build(),
         c -> ConfirmMenu.open(p, ItemBuilder.of(Material.LAVA_BUCKET).name("&cClear your inventory?").build(), () -> p.getInventory().clear(), this::open));
      this.tool(43, "essentials", ItemBuilder.of(Material.LODESTONE).name("&b&lServer Features").lore("&7Turn homes, kits, moderation and more").lore("&7on or off; bans, mutes, vanish").lore("&eClick to open").build(),
         c -> new EssentialsMenu(p).open());
      this.tool(16, "crates", ItemBuilder.of(Material.TRIPWIRE_HOOK).name("&6&lCrate Management").lore("&7Crates, prizes, keys and players").lore("&eClick to open").build(),
         c -> admingui.panel.crates.CrateService.openAdmin(p, this));

      this.set(49, Gui.close(), c -> this.close());
      MainMenuInjector.decorate(this.getInventory(), p);
      this.label(9, Material.LIGHT_BLUE_STAINED_GLASS_PANE, "&b&lManage", "&7Players, worlds and the server");
      this.label(18, Material.LIME_STAINED_GLASS_PANE, "&a&lYourself", "&7Fly, god mode, heal and more");
      this.label(27, Material.ORANGE_STAINED_GLASS_PANE, "&6&lQuick tools", "&7One-click actions", "&cKick and clear ask first");
      this.label(36, Material.PURPLE_STAINED_GLASS_PANE, "&d&lFeatures", "&7Name colors, login, kits, teleports");
      this.fillEmpty(Gui.filler());
   }
}
