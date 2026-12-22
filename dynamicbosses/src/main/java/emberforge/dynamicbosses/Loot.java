package emberforge.dynamicbosses;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Rolls and hands out loot. Everything goes through the saved claims first, and is taken off
 * that list on disk before it is given, so a crash can never hand it out twice.
 */
final class Loot {

    private final DynamicBosses plugin;
    private final Store store;

    Loot(DynamicBosses plugin, Store store) {
        this.plugin = plugin;
        this.store = store;
    }

    /** Puts everyone's loot in the claims. The caller saves. @return the players who earned some */
    Set<UUID> award(Boss b) {
        Settings s = plugin.settings();
        Map<UUID, Double> damage = b.damage();
        // At least the full health, so a scratch before /kill is not "100% of the damage"
        double total = Math.max(b.maxHealth(), damage.values().stream().mapToDouble(d -> d).sum());
        Set<UUID> earned = new HashSet<>();
        damage.forEach((id, dealt) -> {
            double share = dealt / total;
            if (share < s.minShare()) return;
            earned.add(id);
            List<Store.Claim> list = store.claims.computeIfAbsent(id, k -> new ArrayList<>());
            for (LootEntry e : b.def().loot()) {
                int amount = e.roll(share, s.luck());
                if (amount > 0) add(list, e, amount);
            }
            if (list.isEmpty()) store.claims.remove(id);
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.sendMessage(Component.text("You dealt " + Math.round(share * 100) + "% of the damage.", NamedTextColor.GOLD));
        });
        return earned;
    }

    private void add(List<Store.Claim> list, LootEntry e, int amount) {
        if (e.type() == LootEntry.Type.COMMAND) {
            for (int i = 0; i < Math.min(amount, 64); i++) list.add(new Store.Claim(null, e.value()));
            return;
        }
        ItemStack item = e.type() == LootEntry.Type.ITEM ? LootEntry.vanilla(e.value()) : craftEngine(e.value());
        if (item == null) return;
        for (int left = amount; left > 0; left -= item.getMaxStackSize()) {
            list.add(claim(item.asQuantity(Math.min(left, item.getMaxStackSize()))));
        }
    }

    private static Store.Claim claim(ItemStack item) {
        return new Store.Claim(Base64.getEncoder().encodeToString(item.serializeAsBytes()), null);
    }

    private ItemStack craftEngine(String id) {
        if (!Bukkit.getPluginManager().isPluginEnabled("CraftEngine")) {
            plugin.getLogger().warning("Loot '" + id + "' is skipped: CraftEngine isn't installed.");
            return null;
        }
        try {
            ItemStack item = FromCraftEngine.build(id);
            if (item == null) plugin.getLogger().warning("Loot '" + id + "' is skipped: CraftEngine has no such item.");
            return item;
        } catch (LinkageError | RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Loot '" + id + "' is skipped: CraftEngine failed. Is it a version from 26.x?", e);
            return null;
        }
    }

    private static final class FromCraftEngine {
        static ItemStack build(String id) {
            var definition = CraftEngineItems.byId(id);
            ItemStack item = definition == null ? null : definition.buildBukkitItem();
            return item == null || item.isEmpty() ? null : item;
        }
    }

    int waiting(UUID id) {
        return store.claims.getOrDefault(id, List.of()).size();
    }

    /** Gives a player everything saved for them. What doesn't fit stays saved. */
    void deliver(Player p) {
        if (p.isDead() || !p.isOnline()) return;
        List<Store.Claim> list = store.claims.remove(p.getUniqueId());
        if (list == null) return;
        plugin.manager().save(true); // off the list first
        List<Store.Claim> kept = new ArrayList<>();
        List<Component> got = new ArrayList<>();
        boolean full = false;
        for (Store.Claim c : list) {
            if (c.command() != null) {
                run(c.command().replace("%player%", p.getName()));
                continue;
            }
            ItemStack item;
            try {
                item = ItemStack.deserializeBytes(Base64.getDecoder().decode(c.item()));
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING, "A saved item for " + p.getName() + " can't be read. It stays in data.yml.", e);
                kept.add(c);
                continue;
            }
            int before = item.getAmount(), left = 0;
            for (ItemStack rest : p.getInventory().addItem(item.clone()).values()) left += rest.getAmount();
            if (left > 0) {
                kept.add(claim(item.asQuantity(left)));
                full = true;
            }
            if (before > left) got.add(Component.text(before - left + "x ").append(item.effectiveName()));
        }
        if (!kept.isEmpty()) {
            // Commands above may have added something meanwhile
            store.claims.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>()).addAll(kept);
            plugin.manager().save(true);
        }
        p.saveData(); // the items are in the player file right away, not at the next autosave
        if (!got.isEmpty()) {
            p.sendMessage(Component.text("Boss loot: ", NamedTextColor.GOLD)
                .append(Component.join(JoinConfiguration.commas(true), got).color(NamedTextColor.WHITE)));
        }
        if (full) p.sendMessage(Component.text("Your inventory is full. The rest is saved: make room and use /bosses claim.", NamedTextColor.YELLOW));
    }

    private void run(String command) {
        try {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "The loot command '" + command + "' failed", e);
        }
    }
}
