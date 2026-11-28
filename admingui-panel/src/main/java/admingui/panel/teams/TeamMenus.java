package admingui.panel.teams;

import admingui.panel.gui.ChatPrompt;
import admingui.panel.gui.ConfirmMenu;
import admingui.panel.gui.Gui;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.gui.PagedMenu;
import admingui.panel.hooks.VaultHook;
import admingui.panel.text.Messages;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Every team menu. Open the right one with {@link #open(Player)}. */
public final class TeamMenus {
   private static final int CHAT_TIMEOUT = 60;

   private TeamMenus() {
   }

   /** The team hub if the player is in a team, otherwise the create/join screen. */
   public static void open(Player player) {
      TeamManager teams = TeamManager.get();
      if (teams == null) {
         Messages.send(player, "teams.disabled");
         return;
      }
      if (teams.teamOf(player.getUniqueId()) == null) {
         new NoTeamMenu(player, teams).open();
      } else {
         new HubMenu(player, teams).open();
      }
   }

   private static String role(TeamRole role) {
      return Messages.raw("teams.roles." + role.key());
   }

   private static String money(double amount) {
      return VaultHook.format(amount);
   }

   // ================================================================ no team

   private static final class NoTeamMenu extends Menu {
      private final TeamManager teams;

      NoTeamMenu(Player viewer, TeamManager teams) {
         super(viewer, 3, Messages.get(viewer, "teams.menu.no-team-title"));
         this.teams = teams;
      }

      @Override
      protected void render() {
         double cost = this.teams.config().getDouble("teams.create-cost", 0.0);
         this.set(11, ItemBuilder.of(Material.WHITE_BANNER)
            .name(Messages.raw("teams.menu.create-name"))
            .lore(Messages.rawList("teams.menu.create-lore"), "cost", cost > 0.0 ? money(cost) : Messages.raw("teams.menu.free"))
            .build(), click -> ChatPrompt.ask(this.viewer, "teams.prompt.name", CHAT_TIMEOUT, name ->
               ChatPrompt.ask(this.viewer, "teams.prompt.tag", CHAT_TIMEOUT, tag -> this.teams.create(this.viewer, name, tag.equals("-") ? null : tag),
                  "max", String.valueOf(this.teams.config().getInt("teams.tag.max-length", 5))),
               "min", String.valueOf(this.teams.config().getInt("teams.name.min-length", 3)), "max", String.valueOf(this.teams.config().getInt("teams.name.max-length", 16))));

         List<Team> invites = this.teams.invitesFor(this.viewer.getUniqueId());
         this.set(13, ItemBuilder.of(Material.WRITABLE_BOOK)
            .name(Messages.raw("teams.menu.invites-name"), "count", String.valueOf(invites.size()))
            .lore(Messages.rawList("teams.menu.invites-lore"))
            .glow(!invites.isEmpty())
            .build(), click -> new InvitesMenu(this.viewer, this.teams, this).open());

         this.set(15, ItemBuilder.of(Material.OAK_DOOR)
            .name(Messages.raw("teams.menu.browse-name"))
            .lore(Messages.rawList("teams.menu.browse-lore"))
            .build(), click -> new BrowseMenu(this.viewer, this.teams, this).open());

         this.set(22, ItemBuilder.of(Material.GOLDEN_HELMET).name(Messages.raw("teams.menu.top-name")).build(),
            click -> new TopMenu(this.viewer, this.teams, TeamManager.Ranking.LEVEL, this).open());
         this.fillEmpty(Gui.filler());
      }
   }

   private static final class InvitesMenu extends PagedMenu<Team> {
      private final TeamManager teams;

      InvitesMenu(Player viewer, TeamManager teams, Menu parent) {
         super(viewer, 3, Messages.get(viewer, "teams.menu.invites-title"), parent);
         this.teams = teams;
      }

      @Override
      protected List<Team> entries() {
         return this.teams.invitesFor(this.viewer.getUniqueId());
      }

      @Override
      protected ItemStack icon(Team team) {
         return teamIcon(this.teams, team).lore(Messages.rawList("teams.menu.invite-actions")).build();
      }

      @Override
      protected void onEntryClick(Team team, Click click) {
         if (click.right()) {
            this.teams.deny(this.viewer, team.name());
            this.refresh();
         } else {
            this.teams.accept(this.viewer, team.name());
            TeamMenus.open(this.viewer);
         }
      }
   }

   private static final class BrowseMenu extends PagedMenu<Team> {
      private final TeamManager teams;

      BrowseMenu(Player viewer, TeamManager teams, Menu parent) {
         super(viewer, 6, Messages.get(viewer, "teams.menu.browse-title"), parent);
         this.teams = teams;
      }

      @Override
      protected List<Team> entries() {
         List<Team> out = new ArrayList<>(this.teams.all());
         out.sort(Comparator.comparing((Team team) -> !team.open()).thenComparing(Team::xp, Comparator.reverseOrder()));
         return out;
      }

      @Override
      protected ItemStack icon(Team team) {
         ItemBuilder builder = teamIcon(this.teams, team);
         if (team.open() && this.teams.teamOf(this.viewer.getUniqueId()) == null) {
            builder.lore(Messages.raw("teams.menu.click-join"));
         }
         return builder.build();
      }

      @Override
      protected void onEntryClick(Team team, Click click) {
         if (team.open() && this.teams.teamOf(this.viewer.getUniqueId()) == null) {
            this.teams.joinOpen(this.viewer, team.name());
            TeamMenus.open(this.viewer);
         }
      }
   }

   /** Banner icon with a team's tag, level, members and status, used in lists. */
   private static ItemBuilder teamIcon(TeamManager teams, Team team) {
      long online = team.members().keySet().stream().filter(id -> Bukkit.getPlayer(id) != null).count();
      return ItemBuilder.of(Material.WHITE_BANNER)
         .name(Messages.raw("teams.menu.team-icon-name"), "!tag", teams.tagMini(team), "team", team.name())
         .lore(Messages.rawList("teams.menu.team-icon-lore"),
            "level", String.valueOf(teams.level(team)),
            "members", String.valueOf(team.members().size()), "max", String.valueOf(teams.maxMembers(team)),
            "online", String.valueOf(online),
            "owner", team.owner() == null ? "?" : TeamManager.nameOf(team.owner()),
            "status", Messages.raw(team.open() ? "teams.menu.open" : "teams.menu.invite-only"),
            "description", team.description().isEmpty() ? "-" : team.description());
   }

   // ================================================================ hub

   private static final class HubMenu extends Menu {
      private final TeamManager teams;

      HubMenu(Player viewer, TeamManager teams) {
         super(viewer, 5, Messages.get(viewer, "teams.menu.hub-title", "team", teams.teamOf(viewer.getUniqueId()).name()));
         this.teams = teams;
      }

      @Override
      protected void render() {
         Team team = this.teams.teamOf(this.viewer.getUniqueId());
         if (team == null) {
            this.close();
            return;
         }
         UUID me = this.viewer.getUniqueId();
         long[] progress = this.teams.levelProgress(team);

         this.set(4, ItemBuilder.of(Material.WHITE_BANNER)
            .name(Messages.raw("teams.menu.team-icon-name"), "!tag", this.teams.tagMini(team), "team", team.name())
            .lore(Messages.rawList("teams.menu.info-lore"),
               "level", String.valueOf(this.teams.level(team)),
               "xp", String.valueOf(progress[0]), "next", progress[1] == 0L ? "MAX" : String.valueOf(progress[1]),
               "bar", bar(progress[0], progress[1]),
               "members", String.valueOf(team.members().size()), "max", String.valueOf(this.teams.maxMembers(team)),
               "kills", String.valueOf(team.kills()), "deaths", String.valueOf(team.deaths()),
               "bank", money(team.bank()),
               "!role", role(team.role(me)),
               "created", new SimpleDateFormat("yyyy-MM-dd").format(new Date(team.createdAt())),
               "description", team.description().isEmpty() ? "-" : team.description())
            .glow(true)
            .build());

         this.set(19, button(Material.PLAYER_HEAD, "members", "count", String.valueOf(team.members().size())),
            click -> new MembersMenu(this.viewer, this.teams, this).open());

         Location home = team.home();
         this.set(20, button(Material.RED_BED, "home", "home", home == null ? Messages.raw("teams.menu.not-set")
            : home.getWorld().getName() + " " + home.getBlockX() + ", " + home.getBlockY() + ", " + home.getBlockZ()), click -> {
            if (click.right() && team.can(me, TeamPermission.SET_HOME)) {
               this.teams.setHome(this.viewer);
               this.refresh();
            } else {
               this.close();
               this.teams.home(this.viewer);
            }
         });

         this.set(21, button(Material.CHEST, "chest", "rows", String.valueOf(this.teams.chestRows(team))), click -> this.teams.openChest(this.viewer));
         this.set(22, button(Material.GOLD_BLOCK, "bank", "bank", money(team.bank())), click -> new BankMenu(this.viewer, this.teams, this).open());
         this.set(23, button(Material.EXPERIENCE_BOTTLE, "upgrades"), click -> new UpgradesMenu(this.viewer, this.teams, this).open());
         this.set(24, button(Material.WHITE_BANNER, "relations", "allies", String.valueOf(team.allies().size()), "enemies", String.valueOf(team.enemies().size())),
            click -> new RelationsMenu(this.viewer, this.teams, this).open());
         this.set(25, button(Material.GOLDEN_HELMET, "top"), click -> new TopMenu(this.viewer, this.teams, TeamManager.Ranking.LEVEL, this).open());

         this.set(30, button(Material.WRITABLE_BOOK, "invite"), click -> ChatPrompt.ask(this.viewer, "teams.prompt.invite", CHAT_TIMEOUT,
            name -> this.teams.invite(this.viewer, Bukkit.getPlayerExact(name))));

         TeamManager.ChatMode mode = this.teams.chatMode(me);
         this.set(31, button(Material.OAK_SIGN, "chat", "mode", Messages.raw("teams.chat-modes." + mode.name().toLowerCase())), click -> {
            TeamManager.ChatMode next = switch (mode) {
               case PUBLIC -> TeamManager.ChatMode.TEAM;
               case TEAM -> TeamManager.ChatMode.ALLY;
               case ALLY -> TeamManager.ChatMode.PUBLIC;
            };
            this.teams.setChatMode(this.viewer, next);
            this.refresh();
         });

         if (team.can(me, TeamPermission.SETTINGS)) {
            this.set(32, button(Material.COMPARATOR, "settings"), click -> new SettingsMenu(this.viewer, this.teams, this).open());
         }

         if (team.role(me) == TeamRole.OWNER) {
            this.set(40, button(Material.TNT, "disband"), click -> ConfirmMenu.open(this.viewer,
               ItemBuilder.of(Material.TNT).name(Messages.raw("teams.menu.disband-confirm"), "team", team.name()).build(),
               () -> this.teams.disband(this.viewer), this::open));
         } else {
            this.set(40, button(Material.IRON_DOOR, "leave"), click -> ConfirmMenu.open(this.viewer,
               ItemBuilder.of(Material.IRON_DOOR).name(Messages.raw("teams.menu.leave-confirm"), "team", team.name()).build(),
               () -> this.teams.leave(this.viewer), this::open));
         }

         this.set(44, Gui.close(), click -> this.close());
         this.fillEmpty(Gui.filler());
      }
   }

   /** A hub button whose name/lore come from {@code teams.menu.buttons.<key>}. */
   private static ItemStack button(Material material, String key, String... placeholders) {
      return ItemBuilder.of(material)
         .name(Messages.raw("teams.menu.buttons." + key + ".name"), placeholders)
         .lore(Messages.rawList("teams.menu.buttons." + key + ".lore"), placeholders)
         .build();
   }

   private static String bar(long have, long need) {
      int filled = need <= 0L ? 20 : (int)Math.min(20L, have * 20L / need);
      return "<green>" + "|".repeat(filled) + "<dark_gray>" + "|".repeat(20 - filled);
   }

   // ================================================================ members

   private static final class MembersMenu extends PagedMenu<Map.Entry<UUID, TeamRole>> {
      private final TeamManager teams;

      MembersMenu(Player viewer, TeamManager teams, Menu parent) {
         super(viewer, 6, Messages.get(viewer, "teams.menu.members-title"), parent);
         this.teams = teams;
      }

      @Override
      protected List<Map.Entry<UUID, TeamRole>> entries() {
         Team team = this.teams.teamOf(this.viewer.getUniqueId());
         if (team == null) {
            return List.of();
         }
         List<Map.Entry<UUID, TeamRole>> out = new ArrayList<>(team.members().entrySet());
         out.sort(Comparator.<Map.Entry<UUID, TeamRole>, Integer>comparing(entry -> entry.getValue().ordinal())
            .thenComparing(entry -> Bukkit.getPlayer(entry.getKey()) == null)
            .thenComparing(entry -> TeamManager.nameOf(entry.getKey()), String.CASE_INSENSITIVE_ORDER));
         return out;
      }

      @Override
      protected ItemStack icon(Map.Entry<UUID, TeamRole> member) {
         OfflinePlayer player = Bukkit.getOfflinePlayer(member.getKey());
         boolean online = player.isOnline();
         return ItemBuilder.of(Material.PLAYER_HEAD)
            .skull(player)
            .name(Messages.raw("teams.menu.member-name"), "player", TeamManager.nameOf(member.getKey()), "!role", role(member.getValue()))
            .lore(Messages.rawList("teams.menu.member-lore"),
               "status", Messages.raw(online ? "teams.menu.online" : "teams.menu.offline"),
               "!role", role(member.getValue()))
            .build();
      }

      @Override
      protected void onEntryClick(Map.Entry<UUID, TeamRole> member, Click click) {
         if (!member.getKey().equals(this.viewer.getUniqueId())) {
            new MemberMenu(this.viewer, this.teams, member.getKey(), this).open();
         }
      }
   }

   private static final class MemberMenu extends Menu {
      private final TeamManager teams;
      private final UUID target;
      private final Menu parent;

      MemberMenu(Player viewer, TeamManager teams, UUID target, Menu parent) {
         super(viewer, 3, Messages.get(viewer, "teams.menu.member-title", "player", TeamManager.nameOf(target)));
         this.teams = teams;
         this.target = target;
         this.parent = parent;
      }

      @Override
      protected void render() {
         Team team = this.teams.teamOf(this.viewer.getUniqueId());
         if (team == null || team.role(this.target) == null) {
            this.parent.open();
            return;
         }
         String name = TeamManager.nameOf(this.target);
         this.set(4, ItemBuilder.of(Material.PLAYER_HEAD).skull(Bukkit.getOfflinePlayer(this.target))
            .name(Messages.raw("teams.menu.member-name"), "player", name, "!role", role(team.role(this.target))).build());
         this.set(10, button(Material.LIME_DYE, "promote"), click -> {
            this.teams.promote(this.viewer, name, true);
            this.refresh();
         });
         this.set(12, button(Material.ORANGE_DYE, "demote"), click -> {
            this.teams.promote(this.viewer, name, false);
            this.refresh();
         });
         this.set(14, button(Material.IRON_BOOTS, "kick"), click -> ConfirmMenu.open(this.viewer,
            ItemBuilder.of(Material.IRON_BOOTS).name(Messages.raw("teams.menu.kick-confirm"), "player", name).build(),
            () -> {
               this.teams.kick(this.viewer, name);
               this.parent.open();
            }, this::open));
         if (team.role(this.viewer.getUniqueId()) == TeamRole.OWNER) {
            this.set(16, button(Material.NETHER_STAR, "transfer"), click -> ConfirmMenu.open(this.viewer,
               ItemBuilder.of(Material.NETHER_STAR).name(Messages.raw("teams.menu.transfer-confirm"), "player", name).build(),
               () -> {
                  this.teams.transfer(this.viewer, name);
                  this.parent.open();
               }, this::open));
         }
         this.set(22, Gui.back(), click -> this.parent.open());
         this.fillEmpty(Gui.filler());
      }
   }

   // ================================================================ settings and permissions

   private static final class SettingsMenu extends Menu {
      private final TeamManager teams;
      private final Menu parent;

      SettingsMenu(Player viewer, TeamManager teams, Menu parent) {
         super(viewer, 4, Messages.get(viewer, "teams.menu.settings-title"));
         this.teams = teams;
         this.parent = parent;
      }

      @Override
      protected void render() {
         Team team = this.teams.teamOf(this.viewer.getUniqueId());
         if (team == null) {
            this.close();
            return;
         }
         this.set(10, button(Material.NAME_TAG, "rename", "team", team.name()), click -> ChatPrompt.ask(this.viewer, "teams.prompt.rename", CHAT_TIMEOUT,
            name -> this.teams.rename(this.viewer, name),
            "min", String.valueOf(this.teams.config().getInt("teams.name.min-length", 3)), "max", String.valueOf(this.teams.config().getInt("teams.name.max-length", 16))));
         this.set(11, button(Material.OAK_HANGING_SIGN, "tag", "!tag", this.teams.tagMini(team)), click -> ChatPrompt.ask(this.viewer, "teams.prompt.tag-change", CHAT_TIMEOUT,
            tag -> this.teams.setTag(this.viewer, tag), "max", String.valueOf(this.teams.config().getInt("teams.tag.max-length", 5))));
         this.set(12, button(Material.LIME_DYE, "color"), click -> new ColorMenu(this.viewer, this.teams, this).open());
         this.set(13, button(Material.BOOK, "description", "description", team.description().isEmpty() ? "-" : team.description()),
            click -> ChatPrompt.ask(this.viewer, "teams.prompt.description", CHAT_TIMEOUT, text -> this.teams.setDescription(this.viewer, text)));
         this.set(14, ItemBuilder.of(team.friendlyFire() ? Material.IRON_SWORD : Material.WOODEN_SWORD)
            .name(Messages.raw("teams.menu.buttons.friendly-fire.name"))
            .lore(Messages.rawList("teams.menu.buttons.friendly-fire.lore"), "!state", Messages.raw(team.friendlyFire() ? "teams.menu.state-on" : "teams.menu.state-off"))
            .glow(team.friendlyFire())
            .build(), click -> {
            this.teams.toggleFriendlyFire(this.viewer);
            this.refresh();
         });
         this.set(15, ItemBuilder.of(team.open() ? Material.OAK_DOOR : Material.IRON_DOOR)
            .name(Messages.raw("teams.menu.buttons.open.name"))
            .lore(Messages.rawList("teams.menu.buttons.open.lore"), "!state", Messages.raw(team.open() ? "teams.menu.open" : "teams.menu.invite-only"))
            .build(), click -> {
            this.teams.toggleOpen(this.viewer);
            this.refresh();
         });
         this.set(16, button(Material.SHIELD, "permissions"), click -> new PermissionsMenu(this.viewer, this.teams, this).open());
         this.set(31, Gui.back(), click -> this.parent.open());
         this.fillEmpty(Gui.filler());
      }
   }

   private static final class ColorMenu extends Menu {
      private static final String[][] COLORS = {
         {"white", "WHITE_WOOL"}, {"gray", "LIGHT_GRAY_WOOL"}, {"dark_gray", "GRAY_WOOL"}, {"black", "BLACK_WOOL"},
         {"red", "RED_WOOL"}, {"dark_red", "RED_CONCRETE"}, {"gold", "ORANGE_WOOL"}, {"yellow", "YELLOW_WOOL"},
         {"green", "LIME_WOOL"}, {"dark_green", "GREEN_WOOL"}, {"aqua", "LIGHT_BLUE_WOOL"}, {"dark_aqua", "CYAN_WOOL"},
         {"blue", "BLUE_WOOL"}, {"dark_blue", "BLUE_CONCRETE"}, {"light_purple", "MAGENTA_WOOL"}, {"dark_purple", "PURPLE_WOOL"}
      };
      private final TeamManager teams;
      private final Menu parent;

      ColorMenu(Player viewer, TeamManager teams, Menu parent) {
         super(viewer, 4, Messages.get(viewer, "teams.menu.color-title"));
         this.teams = teams;
         this.parent = parent;
      }

      @Override
      protected void render() {
         Team team = this.teams.teamOf(this.viewer.getUniqueId());
         if (team == null) {
            this.close();
            return;
         }
         for (int i = 0; i < COLORS.length; i++) {
            String color = COLORS[i][0];
            this.set(i < 8 ? 9 + i + (i >= 4 ? 1 : 0) : 18 + (i - 8) + (i - 8 >= 4 ? 1 : 0), ItemBuilder.of(COLORS[i][1], Material.WHITE_WOOL)
               .name("<" + color + ">[" + team.tag() + "] " + team.name())
               .lore(color.equals(team.color()) ? Messages.raw("teams.menu.selected") : Messages.raw("teams.menu.click-select"))
               .glow(color.equals(team.color()))
               .build(), click -> {
               this.teams.setColor(this.viewer, color);
               this.refresh();
            });
         }
         if (this.viewer.hasPermission("adminpanel.teams.hexcolor")) {
            this.set(31, button(Material.PAINTING, "hex-color"), click -> ChatPrompt.ask(this.viewer, "teams.prompt.hex", CHAT_TIMEOUT,
               hex -> this.teams.setColor(this.viewer, hex.startsWith("#") ? hex : "#" + hex)));
         }
         this.set(27, Gui.back(), click -> this.parent.open());
         this.fillEmpty(Gui.filler());
      }
   }

   /** Grid of roles (rows) by permissions (columns). Click to toggle. */
   private static final class PermissionsMenu extends Menu {
      private static final TeamRole[] EDITABLE = {TeamRole.ADMIN, TeamRole.MOD, TeamRole.MEMBER, TeamRole.RECRUIT};
      private final TeamManager teams;
      private final Menu parent;
      private int offset;

      PermissionsMenu(Player viewer, TeamManager teams, Menu parent) {
         super(viewer, 6, Messages.get(viewer, "teams.menu.permissions-title"));
         this.teams = teams;
         this.parent = parent;
      }

      @Override
      protected void render() {
         Team team = this.teams.teamOf(this.viewer.getUniqueId());
         if (team == null) {
            this.close();
            return;
         }
         TeamPermission[] all = TeamPermission.values();
         int columns = 8;
         // row 0: permission icons; rows 1-4: one role each; column 0: role labels
         for (int row = 0; row < EDITABLE.length; row++) {
            TeamRole role = EDITABLE[row];
            this.set((row + 1) * 9, ItemBuilder.of(Material.LEATHER_CHESTPLATE).name(role(role)).build());
         }
         for (int column = 0; column < columns && this.offset + column < all.length; column++) {
            TeamPermission permission = all[this.offset + column];
            this.set(column + 1, ItemBuilder.of(permission.icon())
               .name(Messages.raw("teams.permissions." + permission.key() + ".name"))
               .lore(Messages.rawList("teams.permissions." + permission.key() + ".lore"))
               .build());
            for (int row = 0; row < EDITABLE.length; row++) {
               TeamRole role = EDITABLE[row];
               boolean enabled = team.permissions(role).contains(permission);
               this.set((row + 1) * 9 + column + 1, ItemBuilder.of(enabled ? Material.LIME_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE)
                  .name(Messages.raw(enabled ? "teams.menu.permission-on" : "teams.menu.permission-off"),
                     "!role", role(role), "permission", Messages.raw("teams.permissions." + permission.key() + ".name"))
                  .lore(Messages.raw("teams.menu.click-toggle"))
                  .build(), click -> {
                  this.teams.togglePermission(this.viewer, role, permission);
                  this.refresh();
               });
            }
         }
         if (this.offset > 0) {
            this.set(48, Gui.previous(1, 2), click -> {
               this.offset = 0;
               this.refresh();
            });
         }
         if (this.offset + columns < all.length) {
            this.set(50, Gui.next(2, 2), click -> {
               this.offset = columns;
               this.refresh();
            });
         }
         this.set(49, Gui.back(), click -> this.parent.open());
         this.fillEmpty(Gui.filler());
      }
   }

   // ================================================================ bank and upgrades

   private static final class BankMenu extends Menu {
      private static final double[] AMOUNTS = {100.0, 1000.0, 10000.0, 100000.0};
      private final TeamManager teams;
      private final Menu parent;

      BankMenu(Player viewer, TeamManager teams, Menu parent) {
         super(viewer, 4, Messages.get(viewer, "teams.menu.bank-title"));
         this.teams = teams;
         this.parent = parent;
      }

      @Override
      protected void render() {
         Team team = this.teams.teamOf(this.viewer.getUniqueId());
         if (team == null) {
            this.close();
            return;
         }
         this.set(4, ItemBuilder.of(Material.GOLD_BLOCK)
            .name(Messages.raw("teams.menu.bank-balance"), "bank", money(team.bank()))
            .lore(Messages.rawList("teams.menu.bank-lore"), "balance", money(VaultHook.balance(this.viewer)))
            .build());
         if (!VaultHook.available()) {
            this.set(13, ItemBuilder.of(Material.BARRIER).name(Messages.raw("teams.menu.no-economy")).build());
         } else {
            for (int i = 0; i < AMOUNTS.length; i++) {
               double amount = AMOUNTS[i];
               this.set(10 + i, ItemBuilder.of(Material.GOLD_NUGGET).name(Messages.raw("teams.menu.deposit-amount"), "amount", money(amount)).build(), click -> {
                  this.teams.deposit(this.viewer, amount);
                  this.refresh();
               });
               this.set(19 + i, ItemBuilder.of(Material.GOLD_INGOT).name(Messages.raw("teams.menu.withdraw-amount"), "amount", money(amount)).build(), click -> {
                  this.teams.withdraw(this.viewer, amount);
                  this.refresh();
               });
            }
            this.set(15, button(Material.EMERALD, "deposit-custom"), click -> ChatPrompt.ask(this.viewer, "teams.prompt.amount", CHAT_TIMEOUT,
               text -> this.teams.deposit(this.viewer, parseAmount(text))));
            this.set(24, button(Material.EMERALD_BLOCK, "withdraw-custom"), click -> ChatPrompt.ask(this.viewer, "teams.prompt.amount", CHAT_TIMEOUT,
               text -> this.teams.withdraw(this.viewer, parseAmount(text))));
         }
         this.set(31, Gui.back(), click -> this.parent.open());
         this.fillEmpty(Gui.filler());
      }
   }

   static double parseAmount(String text) {
      return admingui.panel.economy.Amounts.parse(text);
   }

   private static final class UpgradesMenu extends Menu {
      private final TeamManager teams;
      private final Menu parent;

      UpgradesMenu(Player viewer, TeamManager teams, Menu parent) {
         super(viewer, 3, Messages.get(viewer, "teams.menu.upgrades-title"));
         this.teams = teams;
         this.parent = parent;
      }

      @Override
      protected void render() {
         Team team = this.teams.teamOf(this.viewer.getUniqueId());
         if (team == null) {
            this.close();
            return;
         }
         int slot = 11;
         for (TeamUpgrade upgrade : TeamUpgrade.values()) {
            int level = team.upgrade(upgrade);
            int max = upgrade.maxLevel(this.teams.config());
            double cost = upgrade.cost(this.teams.config(), level + 1);
            ItemBuilder builder = ItemBuilder.of(upgrade.icon())
               .name(Messages.raw("teams.upgrades." + upgrade.key() + ".name"))
               .lore(Messages.rawList("teams.upgrades." + upgrade.key() + ".lore"), "per-level", String.valueOf(upgrade.perLevel(this.teams.config())))
               .lore(Messages.rawList("teams.menu.upgrade-lore"), "level", String.valueOf(level), "max", String.valueOf(max),
                  "cost", cost < 0.0 ? "-" : money(cost),
                  "team-level", String.valueOf(upgrade.requiredTeamLevel(this.teams.config(), level + 1)))
               .lore(Messages.raw(cost < 0.0 ? "teams.menu.upgrade-maxed" : "teams.menu.click-buy"))
               .glow(level > 0);
            this.set(slot, builder.build(), click -> {
               this.teams.buyUpgrade(this.viewer, upgrade);
               this.refresh();
            });
            slot += 2;
         }
         this.set(22, Gui.back(), click -> this.parent.open());
         this.fillEmpty(Gui.filler());
      }
   }

   // ================================================================ relations and leaderboard

   private record Relation(Team team, String kind) {
   }

   private static final class RelationsMenu extends PagedMenu<Relation> {
      private final TeamManager teams;

      RelationsMenu(Player viewer, TeamManager teams, Menu parent) {
         super(viewer, 4, Messages.get(viewer, "teams.menu.relations-title"), parent);
         this.teams = teams;
      }

      @Override
      protected List<Relation> entries() {
         Team team = this.teams.teamOf(this.viewer.getUniqueId());
         List<Relation> out = new ArrayList<>();
         if (team == null) {
            return out;
         }
         for (Team request : this.teams.allyRequestsFor(team)) {
            out.add(new Relation(request, "request"));
         }
         team.allies().forEach(id -> {
            Team other = this.teams.team(id);
            if (other != null) {
               out.add(new Relation(other, "ally"));
            }
         });
         team.enemies().forEach(id -> {
            Team other = this.teams.team(id);
            if (other != null) {
               out.add(new Relation(other, "enemy"));
            }
         });
         return out;
      }

      @Override
      protected ItemStack icon(Relation relation) {
         Material material = switch (relation.kind()) {
            case "ally" -> Material.LIME_BANNER;
            case "enemy" -> Material.RED_BANNER;
            default -> Material.YELLOW_BANNER;
         };
         return ItemBuilder.of(material)
            .name(Messages.raw("teams.menu.team-icon-name"), "!tag", this.teams.tagMini(relation.team()), "team", relation.team().name())
            .lore(Messages.rawList("teams.menu.relation-" + relation.kind()))
            .build();
      }

      @Override
      protected void onEntryClick(Relation relation, Click click) {
         switch (relation.kind()) {
            case "request" -> this.teams.ally(this.viewer, relation.team().name());
            case "ally", "enemy" -> {
               if (click.shift()) {
                  this.teams.neutral(this.viewer, relation.team().name());
               }
            }
            default -> {
            }
         }
         this.refresh();
      }

      @Override
      protected void renderFooter() {
         this.set(this.footer(0), button(Material.LIME_DYE, "ally-request"), click -> ChatPrompt.ask(this.viewer, "teams.prompt.ally", CHAT_TIMEOUT,
            name -> this.teams.ally(this.viewer, name)));
         this.set(this.footer(8), button(Material.RED_DYE, "enemy-declare"), click -> ChatPrompt.ask(this.viewer, "teams.prompt.enemy", CHAT_TIMEOUT,
            name -> this.teams.enemy(this.viewer, name)));
      }
   }

   private static final class TopMenu extends PagedMenu<Team> {
      private final TeamManager teams;
      private final TeamManager.Ranking ranking;
      private final Menu parent;

      TopMenu(Player viewer, TeamManager teams, TeamManager.Ranking ranking, Menu parent) {
         super(viewer, 6, Messages.get(viewer, "teams.menu.top-title", "ranking", Messages.raw("teams.rankings." + ranking.name().toLowerCase())), parent);
         this.teams = teams;
         this.ranking = ranking;
         this.parent = parent;
      }

      @Override
      protected List<Team> entries() {
         return this.teams.top(this.ranking);
      }

      @Override
      protected ItemStack icon(Team team) {
         int place = this.entries().indexOf(team) + 1;
         Material material = place == 1 ? Material.GOLD_BLOCK : place == 2 ? Material.IRON_BLOCK : place == 3 ? Material.COPPER_BLOCK : Material.WHITE_BANNER;
         return ItemBuilder.of(material)
            .name(Messages.raw("teams.menu.top-entry"), "place", String.valueOf(place), "!tag", this.teams.tagMini(team), "team", team.name())
            .lore(Messages.rawList("teams.menu.top-lore"),
               "level", String.valueOf(this.teams.level(team)), "kills", String.valueOf(team.kills()),
               "bank", money(team.bank()), "members", String.valueOf(team.members().size()))
            .glow(place <= 3)
            .build();
      }

      @Override
      protected void onEntryClick(Team team, Click click) {
      }

      @Override
      protected void renderFooter() {
         TeamManager.Ranking[] all = TeamManager.Ranking.values();
         TeamManager.Ranking next = all[(this.ranking.ordinal() + 1) % all.length];
         this.set(this.footer(8), ItemBuilder.of(Material.HOPPER)
            .name(Messages.raw("teams.menu.sort-by"), "ranking", Messages.raw("teams.rankings." + this.ranking.name().toLowerCase()))
            .lore(Messages.raw("teams.menu.click-sort"), "next", Messages.raw("teams.rankings." + next.name().toLowerCase()))
            .build(), click -> new TopMenu(this.viewer, this.teams, next, this.parent).open());
      }
   }
}
