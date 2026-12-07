package emberforge.antiLag.gui;

import emberforge.antiLag.AntiLag;
import emberforge.antiLag.util.Msg;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Items from the last cleanups that players can take back for a while. */
public final class LostItems implements Listener {
    private static final int PER_PAGE = 45;

    private final AntiLag plugin;
    private final List<ItemStack> items = new ArrayList<>();
    private long expiresAt;

    public LostItems(AntiLag plugin) {
        this.plugin = plugin;
    }

    private static final class Holder implements InventoryHolder {
        final int page;
        Inventory inventory;

        Holder(int page) {
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    public boolean enabled() {
        return plugin.getConfig().getBoolean("lost-and-found.enabled", true);
    }

    /** Adds items from a cleanup and restarts the timer. */
    public void add(List<ItemStack> removed) {
        if (!enabled() || removed.isEmpty()) {
            return;
        }
        expireIfDue();
        int max = Math.max(1, plugin.getConfig().getInt("lost-and-found.max-stacks", 540));
        for (ItemStack stack : removed) {
            if (items.size() >= max) {
                break;
            }
            items.add(stack);
        }
        expiresAt = System.currentTimeMillis() + plugin.getConfig().getLong("lost-and-found.keep-seconds", 120) * 1000L;
        refreshViewers();
    }

    public boolean hasItems() {
        expireIfDue();
        return !items.isEmpty();
    }

    public int size() {
        expireIfDue();
        return items.size();
    }

    public long secondsLeft() {
        return Math.max(0, (expiresAt - System.currentTimeMillis()) / 1000);
    }

    /** Called every second by the main timer. */
    public void tick() {
        if (!items.isEmpty() && System.currentTimeMillis() >= expiresAt) {
            items.clear();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder) {
                    p.closeInventory();
                }
            }
        }
    }

    private void expireIfDue() {
        if (System.currentTimeMillis() >= expiresAt) {
            items.clear();
        }
    }

    public void clear() {
        items.clear();
        refreshViewers();
    }

    public void open(Player player, int page) {
        if (!hasItems()) {
            player.sendMessage(Msg.prefixed("lost-empty"));
            return;
        }
        int pages = Math.max(1, (items.size() + PER_PAGE - 1) / PER_PAGE);
        page = Math.max(0, Math.min(page, pages - 1));
        Holder holder = new Holder(page);
        Inventory inv = Bukkit.createInventory(holder, 54,
            Msg.color(Msg.raw("lost-title") + " &8(" + (page + 1) + "/" + pages + ")"));
        holder.inventory = inv;
        for (int i = 0; i < PER_PAGE; i++) {
            int index = page * PER_PAGE + i;
            if (index >= items.size()) {
                break;
            }
            inv.setItem(i, items.get(index).clone());
        }
        ItemStack filler = button(Material.GRAY_STAINED_GLASS_PANE, " ", null);
        for (int i = 45; i < 54; i++) {
            inv.setItem(i, filler);
        }
        if (page > 0) {
            inv.setItem(45, button(Material.ARROW, "Previous page", null));
        }
        if (page < pages - 1) {
            inv.setItem(53, button(Material.ARROW, "Next page", null));
        }
        inv.setItem(49, button(Material.CLOCK, items.size() + " lost item stacks",
            "Gone in " + Msg.time(secondsLeft()) + ". Click an item to take it."));
        player.openInventory(inv);
    }

    private static ItemStack button(Material material, String name, String lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Component.text(name, NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        if (lore != null) {
            meta.lore(List.of(Component.text(lore, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
        }
        stack.setItemMeta(meta);
        return stack;
    }

    private void refreshViewers() {
        Bukkit.getScheduler().runTask(plugin, this::refreshNow);
    }

    private void refreshNow() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder h) {
                if (items.isEmpty()) {
                    p.closeInventory();
                } else {
                    open(p, h.page);
                }
            }
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder)) {
            return;
        }
        event.setCancelled(true); // nothing can be put in or moved around
        if (!(event.getWhoClicked() instanceof Player player) || event.getRawSlot() < 0 || event.getRawSlot() >= 54) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot == 45 && holder.page > 0) {
            Bukkit.getScheduler().runTask(plugin, () -> open(player, holder.page - 1));
        } else if (slot == 53) {
            Bukkit.getScheduler().runTask(plugin, () -> open(player, holder.page + 1));
        } else if (slot < PER_PAGE) {
            int index = holder.page * PER_PAGE + slot;
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || index >= items.size() || !items.get(index).isSimilar(clicked)
                || items.get(index).getAmount() != clicked.getAmount()) {
                refreshViewers(); // someone else took it first
                return;
            }
            ItemStack taken = items.remove(index);
            for (ItemStack overflow : player.getInventory().addItem(taken).values()) {
                player.getWorld().dropItem(player.getLocation(), overflow);
            }
            refreshViewers();
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }

    public static boolean isViewing(HumanEntity e) {
        return e.getOpenInventory().getTopInventory().getHolder() instanceof Holder;
    }
}
