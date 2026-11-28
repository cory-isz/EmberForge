package admingui.panel.teams;

import admingui.panel.extras.AsyncYamlSaver;
import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/** Reads and writes {@code teams.yml}. Saving happens off the main thread via {@link AsyncYamlSaver}. */
final class TeamStore {
   private final JavaPlugin plugin;
   private final File file;

   TeamStore(JavaPlugin plugin) {
      this.plugin = plugin;
      this.file = new File(plugin.getDataFolder(), "teams.yml");
   }

   /** Loads every team. Chest contents are returned separately because inventories need the manager to create them. */
   List<Loaded> load() {
      List<Loaded> out = new ArrayList<>();
      if (!this.file.exists()) {
         return out;
      }

      YamlConfiguration yaml = YamlConfiguration.loadConfiguration(this.file);
      ConfigurationSection teams = yaml.getConfigurationSection("teams");
      if (teams == null) {
         return out;
      }

      for (String key : teams.getKeys(false)) {
         ConfigurationSection section = teams.getConfigurationSection(key);
         if (section == null) {
            continue;
         }
         try {
            Team team = new Team(UUID.fromString(key), section.getString("name"), section.getString("tag", ""), section.getLong("created", System.currentTimeMillis()));
            team.color(section.getString("color", "gray"));
            team.description(section.getString("description", ""));
            team.home(section.getLocation("home"));
            team.friendlyFire(section.getBoolean("friendly-fire"));
            team.open(section.getBoolean("open"));
            team.bank(section.getDouble("bank"));
            team.xp(section.getLong("xp"));
            team.kills(section.getInt("kills"));
            team.deaths(section.getInt("deaths"));

            ConfigurationSection members = section.getConfigurationSection("members");
            if (members != null) {
               for (String member : members.getKeys(false)) {
                  team.membersMutable().put(UUID.fromString(member), TeamRole.parse(members.getString(member), TeamRole.MEMBER));
               }
            }

            ConfigurationSection permissions = section.getConfigurationSection("permissions");
            if (permissions != null) {
               for (TeamRole role : TeamRole.values()) {
                  if (permissions.contains(role.key())) {
                     Set<TeamPermission> set = team.permissionsMutable(role);
                     set.clear();
                     for (String name : permissions.getStringList(role.key())) {
                        TeamPermission permission = TeamPermission.parse(name);
                        if (permission != null) {
                           set.add(permission);
                        }
                     }
                  }
               }
            }

            for (String ally : section.getStringList("allies")) {
               team.alliesMutable().add(UUID.fromString(ally));
            }
            for (String enemy : section.getStringList("enemies")) {
               team.enemiesMutable().add(UUID.fromString(enemy));
            }

            ConfigurationSection upgrades = section.getConfigurationSection("upgrades");
            if (upgrades != null) {
               for (TeamUpgrade upgrade : TeamUpgrade.values()) {
                  team.upgrade(upgrade, upgrades.getInt(upgrade.key(), 0));
               }
            }

            List<?> chest = section.getList("chest");
            ItemStack[] items = chest == null ? new ItemStack[0] : chest.stream().map(item -> item instanceof ItemStack stack ? stack : null).toArray(ItemStack[]::new);
            if (team.name() != null && !team.members().isEmpty()) {
               out.add(new Loaded(team, items));
            }
         } catch (IllegalArgumentException e) {
            this.plugin.getLogger().warning("Skipping broken team entry " + key + " in teams.yml: " + e.getMessage());
         }
      }
      return out;
   }

   record Loaded(Team team, ItemStack[] chest) {
   }

   void save(Collection<Team> teams) {
      AsyncYamlSaver.save(this.plugin, this.file, () -> serialize(teams));
   }

   private static String serialize(Collection<Team> teams) {
      YamlConfiguration yaml = new YamlConfiguration();
      yaml.options().setHeader(List.of("AdminGUIPanel teams. Edit with the server stopped, or use /team admin."));
      for (Team team : teams) {
         String path = "teams." + team.id();
         yaml.set(path + ".name", team.name());
         yaml.set(path + ".tag", team.tag());
         yaml.set(path + ".color", team.color());
         yaml.set(path + ".description", team.description());
         yaml.set(path + ".created", team.createdAt());
         yaml.set(path + ".home", team.home());
         yaml.set(path + ".friendly-fire", team.friendlyFire());
         yaml.set(path + ".open", team.open());
         yaml.set(path + ".bank", team.bank());
         yaml.set(path + ".xp", team.xp());
         yaml.set(path + ".kills", team.kills());
         yaml.set(path + ".deaths", team.deaths());
         for (Map.Entry<UUID, TeamRole> member : team.members().entrySet()) {
            yaml.set(path + ".members." + member.getKey(), member.getValue().key());
         }
         for (TeamRole role : TeamRole.values()) {
            if (role != TeamRole.OWNER) {
               Set<TeamPermission> set = EnumSet.noneOf(TeamPermission.class);
               set.addAll(team.permissions(role));
               yaml.set(path + ".permissions." + role.key(), set.stream().map(TeamPermission::key).toList());
            }
         }
         yaml.set(path + ".allies", team.allies().stream().map(UUID::toString).toList());
         yaml.set(path + ".enemies", team.enemies().stream().map(UUID::toString).toList());
         for (TeamUpgrade upgrade : TeamUpgrade.values()) {
            yaml.set(path + ".upgrades." + upgrade.key(), team.upgrade(upgrade));
         }
         if (team.chest != null) {
            // Arrays.asList, not List.of: empty slots are null and List.of rejects nulls.
            yaml.set(path + ".chest", java.util.Arrays.asList(team.chest.getContents()));
         }
      }
      return yaml.saveToString();
   }
}
