package emberforge.dynamicbosses;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Pattern;

/** The settings menu: its clicks, and answers typed in chat. */
final class Gui implements Listener {

    private static final Pattern OLD_CODES = Pattern.compile("[&§][0-9a-fk-orA-FK-OR]");

    /** A question waiting for an answer in chat. The answer returns what is wrong with it, or null. */
    private record Question(Function<String, String> answer, Page back) {
    }

    final DynamicBosses plugin;
    final Editor editor;
    private final Properties help = new Properties();
    private final Map<UUID, Question> questions = new ConcurrentHashMap<>();

    Gui(DynamicBosses plugin) {
        this.plugin = plugin;
        editor = new Editor(plugin);
        try (InputStream in = plugin.getResource("gui.properties")) {
            help.load(new InputStreamReader(java.util.Objects.requireNonNull(in), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean may(Player p) {
        return p.hasPermission("dynamicbosses.gui");
    }

    void open(Player p) {
        questions.remove(p.getUniqueId());
        new Pages.Main(this, p).open();
    }

    private String about(String file, String path) {
        if (file.equals(Editor.MESSAGES)) {
            if (path.startsWith("per-boss.")) path = path.substring(path.lastIndexOf('.') + 1);
            return help.getProperty("msg." + path, "PAPER|");
        }
        String key = file.equals(Editor.BOSSES) ? path.substring(path.indexOf('.') + 1) : path;
        String exact = help.getProperty(key);
        return exact != null ? exact : help.getProperty(key.substring(key.lastIndexOf('.') + 1), "PAPER|");
    }

    Material icon(String file, String path) {
        String s = about(file, path);
        Material m = Material.matchMaterial(s.substring(0, s.indexOf('|')));
        return m == null || !m.isItem() ? Material.PAPER : m;
    }

    String help(String file, String path) {
        String s = about(file, path);
        return s.substring(s.indexOf('|') + 1);
    }

    static void bad(Player p, String text) {
        p.sendMessage(Component.text(text, NamedTextColor.RED));
        Keys.click(p, "block.note_block.bass");
    }

    // ------------------------------------------------------------------ chat answers

    void ask(Page from, String question, String current, Function<String, String> answer) {
        Player p = from.player;
        questions.put(p.getUniqueId(), new Question(answer, from));
        p.closeInventory();
        p.sendMessage(Component.text(question + " Or type cancel.", NamedTextColor.GOLD));
        if (current != null && !current.isEmpty() && current.length() <= 256 && current.chars().noneMatch(c -> c < ' ' || c == '§')) {
            p.sendMessage(Component.text("[Click here to edit the current text]", NamedTextColor.AQUA).clickEvent(ClickEvent.suggestCommand(current)));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void chat(AsyncChatEvent e) {
        Question q = questions.remove(e.getPlayer().getUniqueId());
        if (q == null) return;
        e.setCancelled(true);
        String text = e.signedMessage().message().trim();
        plugin.runNextTick(() -> answer(e.getPlayer(), q, text));
    }

    private void answer(Player p, Question q, String text) {
        if (!p.isOnline() || !may(p)) return;
        if (!text.equalsIgnoreCase("cancel")) {
            String problem = q.answer().apply(text);
            if (problem != null) {
                bad(p, problem);
                p.sendMessage(Component.text("Try again, or type cancel.", NamedTextColor.GOLD));
                questions.putIfAbsent(p.getUniqueId(), q);
                return;
            }
            if (OLD_CODES.matcher(text).find()) p.sendMessage(Component.text("Codes like &c don't work here. Use <red> instead.", NamedTextColor.YELLOW));
        }
        if (!p.isDead()) q.back().open();
    }

    @EventHandler
    void quit(PlayerQuitEvent e) {
        questions.remove(e.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------ clicks

    private static Page pageOf(Player p) {
        return p.getOpenInventory().getTopInventory().getHolder(false) instanceof Page page ? page : null;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    void click(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Page page)) return;
        e.setCancelled(true);
        ClickType type = e.getClick();
        // A fast second click also sends DOUBLE_CLICK after its own LEFT
        if (type == ClickType.DOUBLE_CLICK || e.getRawSlot() < 0 || !(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot();
        var own = slot >= page.getInventory().getSize() && e.getCurrentItem() != null ? e.getCurrentItem().clone() : null;
        Page.Click action = page.at(slot);
        plugin.runNextTick(() -> { // menus must not be opened or closed inside this event
            if (pageOf(p) != page) return;
            if (!may(p)) p.closeInventory();
            else if (own != null) {
                if (type == ClickType.LEFT && !own.isEmpty()) page.ownItem(own);
            } else if (action != null) action.on(type);
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    void drag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof Page) e.setCancelled(true);
    }

    /** Without the listener the buttons would be ordinary items. */
    void closeAll() {
        questions.clear();
        for (Player p : Bukkit.getOnlinePlayers()) if (pageOf(p) != null) p.closeInventory();
    }
}
