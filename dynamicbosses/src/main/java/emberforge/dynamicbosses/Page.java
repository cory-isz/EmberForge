package emberforge.dynamicbosses;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One screen of the menu: a list of buttons above a row with back, previous and next. */
abstract class Page implements InventoryHolder {

    interface Click {
        void on(ClickType type);
    }

    record Button(ItemStack item, Click click) {
    }

    final Gui gui;
    final Player player;
    private final Page back;
    private final String title;
    private final Map<Integer, Click> clicks = new HashMap<>();
    private Inventory inventory;
    private int page;

    Page(Gui gui, Player player, Page back, String title) {
        this.gui = gui;
        this.player = player;
        this.back = back;
        this.title = title;
    }

    /** @return null when there is nothing to show any more, which goes back */
    abstract List<Button> buttons();

    /** The player clicked an item in their own inventory. */
    void ownItem(ItemStack item) {
    }

    @Override
    public final Inventory getInventory() {
        return inventory;
    }

    final Click at(int slot) {
        return clicks.get(slot);
    }

    final void open() {
        List<Button> buttons = buttons();
        if (buttons == null) {
            if (back != null) back.open();
            return;
        }
        int rows = Math.max(2, Math.min(6, (buttons.size() + 8) / 9 + 1));
        inventory = Bukkit.createInventory(this, rows * 9, Component.text(title));
        draw(buttons);
        player.openInventory(inventory);
    }

    final void redraw() {
        List<Button> buttons = buttons();
        if (buttons == null) open();
        else draw(buttons);
    }

    private void draw(List<Button> buttons) {
        int space = inventory.getSize() - 9;
        int last = Math.max(0, (buttons.size() - 1) / space);
        page = Math.max(0, Math.min(page, last));
        inventory.clear();
        clicks.clear();
        for (int i = 0; i < space && page * space + i < buttons.size(); i++) put(i, buttons.get(page * space + i));
        for (int i = space; i < space + 9; i++) inventory.setItem(i, item(Material.GRAY_STAINED_GLASS_PANE, Component.empty(), List.of()));
        if (back != null) put(space, new Button(item(Material.ARROW, "Back"), t -> back.open()));
        if (page > 0) put(space + 3, new Button(item(Material.SPECTRAL_ARROW, "Previous page"), t -> turn(-1)));
        if (page < last) put(space + 5, new Button(item(Material.SPECTRAL_ARROW, "Next page"), t -> turn(1)));
        put(space + 8, new Button(item(Material.BARRIER, "Close"), t -> player.closeInventory()));
    }

    private void turn(int by) {
        page += by;
        redraw();
    }

    private void put(int slot, Button b) {
        inventory.setItem(slot, b.item());
        if (b.click() != null) clicks.put(slot, b.click());
    }

    /** Shows the result of a change. */
    final void done(String problem) {
        if (problem != null) Gui.bad(player, problem);
        else Keys.click(player, "ui.button.click");
        redraw();
    }

    // ------------------------------------------------------------------ items

    static ItemStack item(Material icon, String name, String... lore) {
        List<Component> lines = new ArrayList<>();
        for (String l : lore) lines.addAll(wrap(l, NamedTextColor.GRAY));
        return item(icon, Component.text(name, NamedTextColor.GOLD), lines);
    }

    static ItemStack item(Material icon, Component name, List<Component> lore) {
        return dress(ItemStack.of(icon), name, lore);
    }

    static ItemStack dress(ItemStack item, Component name, List<Component> lore) {
        item.editMeta(m -> {
            if (name != null) m.displayName(plain(name));
            m.lore(lore.stream().map(Page::plain).toList());
            m.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_DYE);
        });
        return item;
    }

    private static Component plain(Component c) {
        return c.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    /** Splits a long text at spaces, or anywhere if it has none. */
    static List<Component> wrap(String text, NamedTextColor color) {
        List<Component> out = new ArrayList<>();
        String rest = text.replace('\n', ' ');
        while (rest.length() > 45 && out.size() < 12) {
            int cut = rest.lastIndexOf(' ', 45);
            if (cut < 15) cut = 45;
            out.add(Component.text(rest.substring(0, cut), color));
            rest = rest.substring(cut).stripLeading();
        }
        if (!rest.isEmpty()) out.add(Component.text(rest.length() > 45 ? rest.substring(0, 45) + "..." : rest, color));
        return out;
    }
}
