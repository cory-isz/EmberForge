package emberforge.dynamicbosses;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/** Every screen of the settings menu. */
final class Pages {

    /** Settings that are read as whole numbers. */
    private static final Pattern WHOLE = Pattern.compile(".*-ticks?|cooldown|length|max-attempts|biome-probes|(min|max)-distance|max-targets|slowness-level");
    private static final Pattern TIME = Pattern.compile("(?!freeze-).*-ticks?|cooldown|length");
    private static final Pattern NEW_ID = Pattern.compile("[a-z][a-z0-9_-]{0,31}");

    private Pages() {
    }

    private static String pretty(String key) {
        String s = key.replace('-', ' ').replace('_', ' ');
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String last(String path) {
        return path.substring(path.lastIndexOf('.') + 1);
    }

    private static String trim(double d) {
        return BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();
    }

    /** Null if it isn't valid. */
    private static Component styled(String text) {
        try {
            return MiniMessage.miniMessage().deserialize(text);
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ settings

    /** A screen that changes one of the settings files. */
    abstract static class Settings extends Page {

        final String file;
        YamlConfiguration yml;

        Settings(Page back, String file, String title) {
            super(back.gui, back.player, back, title);
            this.file = file;
        }

        @Override
        final List<Button> buttons() {
            yml = gui.editor.load(file);
            if (yml == null) {
                return List.of(new Button(item(Material.BARRIER, file + " can't be read", "It has a mistake in it. Fix the file first. /bosses reload shows where."), null));
            }
            return settings();
        }

        abstract List<Button> settings();

        final Object value(String path) {
            Object own = yml.get(path);
            return own == null ? gui.editor.fallback(file, yml, path) : own;
        }

        final String change(String path, Consumer<YamlConfiguration> edit) {
            return gui.editor.change(file, path, edit);
        }

        final String set(String path, Object value) {
            return change(path, y -> y.set(path, value));
        }

        /** A button for whatever kind of setting this is. */
        final Button setting(String path) {
            Object def = gui.editor.fallback(file, yml, path);
            String key = last(path);
            if (def instanceof ConfigurationSection) return new Button(describe(path, null, "Click to open"), t -> new Group(this, file, path).open());
            if (def instanceof Boolean) return toggle(path);
            if (def instanceof Number) return number(path, (Number) def);
            if (key.equals("type")) return choice(path, BossDef.names(BossDef.Type.values()));
            if (key.equals("bar-color")) return choice(path, BossDef.BAR_COLORS);
            if (key.equals("bar-style")) return choice(path, BossDef.BAR_STYLES);
            if (key.equals("worlds")) return new Button(describe(path, list(path).isEmpty() ? "every normal world" : listed(path), "Click to choose"), t -> new Worlds(this, path).open());
            if (key.equals("biomes")) return new Button(describe(path, listed(path), "Click to choose"), t -> new Biomes(this, path).open());
            if (key.equals("ring-ticks")) return ticks(path);
            return text(path, def == null ? "" : String.valueOf(def));
        }

        final List<Object> list(String path) {
            return value(path) instanceof List<?> l ? new ArrayList<>(l) : new ArrayList<>();
        }

        private String listed(String path) {
            return String.join(", ", list(path).stream().map(String::valueOf).toList());
        }

        private ItemStack describe(String path, String now, String... controls) {
            List<Component> lore = new ArrayList<>(wrap(gui.help(file, path), NamedTextColor.GRAY));
            if (now != null) {
                lore.add(Component.empty());
                lore.addAll(wrap("Now: " + now, NamedTextColor.WHITE));
            }
            lore.add(Component.empty());
            for (String c : controls) lore.add(Component.text(c, NamedTextColor.YELLOW));
            if (now != null && yml.contains(path)) lore.add(Component.text("F: back to the default", NamedTextColor.DARK_GRAY));
            return item(gui.icon(file, path), Component.text(pretty(last(path)), NamedTextColor.GOLD), lore);
        }

        private Click orReset(String path, Click click) {
            return t -> {
                if (t == ClickType.SWAP_OFFHAND) done(set(path, null));
                else click.on(t);
            };
        }

        private Button toggle(String path) {
            boolean on = value(path) instanceof Boolean b ? b : Boolean.TRUE.equals(gui.editor.fallback(file, yml, path));
            ItemStack item = describe(path, on ? "on" : "off", "Click to turn " + (on ? "off" : "on"));
            if (last(path).equals("enabled")) item = item.withType(on ? Material.LIME_DYE : Material.GRAY_DYE);
            return new Button(item, orReset(path, t -> done(set(path, !on))));
        }

        private Button number(String path, Number def) {
            String key = last(path);
            boolean whole = WHOLE.matcher(key).matches();
            double now = value(path) instanceof Number n ? n.doubleValue() : def.doubleValue();
            double size = Math.abs(def.doubleValue());
            BigDecimal step = new BigDecimal(size >= 1000 ? "100" : size >= 100 ? "10" : size >= 5 || whole || def instanceof Integer ? "1" : size < 0.5 ? "0.01" : "0.1");
            BigDecimal big = step.multiply(BigDecimal.TEN);
            String extra = TIME.matcher(key).matches() ? " (" + trim(Math.round(now / 20 * 100) / 100.0) + " s)"
                : key.equals("damage") || key.equals("health") ? " (" + trim(now / 2) + " hearts)" : "";
            ItemStack item = describe(path, trim(now) + extra + ", default " + trim(def.doubleValue()),
                "Left / right click: +" + step + " / -" + step, "With shift: +" + big.toPlainString() + " / -" + big.toPlainString(), "Q: type a number");
            return new Button(item, orReset(path, t -> {
                switch (t) {
                    case LEFT -> step(path, now, step, def, whole);
                    case RIGHT -> step(path, now, step.negate(), def, whole);
                    case SHIFT_LEFT -> step(path, now, big, def, whole);
                    case SHIFT_RIGHT -> step(path, now, big.negate(), def, whole);
                    case DROP, CONTROL_DROP -> gui.ask(this, "Type the new number for \"" + pretty(key) + "\" in chat.", null, s -> {
                        try {
                            double d = Double.parseDouble(s.replace(',', '.'));
                            if (Double.isFinite(d)) return set(path, stored(d, def, whole));
                        } catch (NumberFormatException e) {
                            // same message
                        }
                        return "That is not a number.";
                    });
                    default -> { }
                }
            }));
        }

        private void step(String path, double now, BigDecimal by, Number def, boolean whole) {
            done(set(path, stored(BigDecimal.valueOf(now).add(by).doubleValue(), def, whole)));
        }

        private static Object stored(double d, Number def, boolean whole) {
            if (whole) d = Math.rint(d);
            else d = BigDecimal.valueOf(d).setScale(4, RoundingMode.HALF_UP).doubleValue();
            return d == Math.rint(d) && Math.abs(d) < 1e9 && (whole || def instanceof Integer) ? (Object) (int) d : (Object) d;
        }

        private Button choice(String path, List<String> options) {
            String now = String.valueOf(value(path)).toLowerCase(Locale.ROOT);
            return new Button(describe(path, now, "Click for the next one"), orReset(path, t -> {
                int i = options.indexOf(now) + (t.isRightClick() ? -1 : 1);
                String next = options.get(Math.floorMod(i, options.size()));
                Boss live = gui.plugin.manager().boss();
                if (last(path).equals("type") && live != null && path.toLowerCase(Locale.ROOT).equals(live.def().id() + ".type")) {
                    done("This boss is alive right now. Change its type when it is gone.");
                } else done(set(path, next));
            }));
        }

        private Button ticks(String path) {
            return new Button(describe(path, listed(path), "Click to type them"), orReset(path, t ->
                gui.ask(this, "Type the ticks in chat, for example 24, 38, 52 (20 = 1 second).", listed(path), s -> {
                    List<Integer> out = new ArrayList<>();
                    try {
                        for (String part : s.split("[,\\s]+")) out.add(Integer.parseInt(part));
                    } catch (NumberFormatException e) {
                        return "Type whole numbers with commas between them.";
                    }
                    return out.isEmpty() || out.size() > 50 ? "Give 1 to 50 numbers." : set(path, out);
                })));
        }

        private Button text(String path, String def) {
            String key = last(path), now = String.valueOf(value(path) == null ? "" : value(path));
            boolean message = file.equals(Editor.MESSAGES), own = path.startsWith("per-boss."), sound = key.endsWith("-sound"), color = key.equals("color");
            List<String> controls = new ArrayList<>(List.of("Click to type a new one"));
            if (message) controls.add("Right click: turn it off");
            if (sound) controls.add("Right click: listen");
            String shown = own && !yml.contains(path) ? "same as the other bosses" : now.isEmpty() ? "off" : now;
            ItemStack item = describe(path, shown, controls.toArray(String[]::new));
            Component look = message || key.equals("name") ? styled(now) : null;
            if (look != null && !now.isEmpty()) {
                item.editMeta(m -> {
                    List<Component> lore = new ArrayList<>(m.lore() == null ? List.of() : m.lore());
                    lore.addFirst(Component.empty());
                    lore.addFirst(Component.text().color(NamedTextColor.WHITE).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false).append(look).build());
                    m.lore(lore);
                });
            }
            TextColor tint = color ? Section.parseColor(now) : null;
            if (tint != null) item.editMeta(LeatherArmorMeta.class, m -> m.setColor(Color.fromRGB(tint.value())));
            return new Button(item, orReset(path, t -> {
                if (t.isRightClick() && message) done(set(path, ""));
                else if (t.isRightClick() && sound) listen(now);
                else if (t.isLeftClick() || t.isRightClick()) {
                    String how = sound ? "Type a sound in chat, such as entity.wither.spawn, or none." : color ? "Type a colour in chat, such as #ff8800 or red."
                        : message || key.equals("name") ? "Type the new text in chat. Colours look like <red> or <#ff8800>." : "Type the new value in chat.";
                    gui.ask(this, how, own && !yml.contains(path) ? String.valueOf(value(key)) : now, s -> s.isEmpty() ? "Type something." : set(path, s));
                }
            }));
        }

        private void listen(String sound) {
            if (!sound.equals("none") && Key.parseable(sound)) player.playSound(Sound.sound(Key.key(sound), Sound.Source.MASTER, 1, 0.7f));
        }
    }

    /** Everything in one section of a file. */
    static final class Group extends Settings {

        private final String path;

        Group(Page back, String file, String path) {
            super(back, file, path.isEmpty() ? file.equals(Editor.MESSAGES) ? "Messages" : "General settings" : pretty(last(path)));
            this.path = path;
        }

        @Override
        List<Button> settings() {
            ConfigurationSection def = path.isEmpty() ? gui.plugin.bundled(file) : (ConfigurationSection) gui.editor.fallback(file, yml, path);
            if (def == null) return null; // the boss is another type now
            List<Button> out = new ArrayList<>();
            for (String key : def.getKeys(false)) if (!key.equals("per-boss")) out.add(setting(path.isEmpty() ? key : path + "." + key));
            return out;
        }
    }

    // ------------------------------------------------------------------ bosses

    static final class Main extends Settings {

        Main(Gui gui, Player player) {
            super(new Root(gui, player), Editor.BOSSES, "DynamicBosses");
        }

        @Override
        List<Button> settings() {
            List<Button> out = new ArrayList<>();
            for (String id : yml.getKeys(false)) {
                if (yml.isConfigurationSection(id)) {
                    boolean on = yml.getBoolean(id + ".enabled", true);
                    out.add(new Button(item(head(Editor.type(yml, id)), name(this, id), wrap((on ? "On" : "Turned off") + ". Click to change its attacks, drops, looks and messages.", NamedTextColor.GRAY)),
                        t -> new BossPage(this, id).open()));
                }
            }
            for (BossDef.Type type : BossDef.Type.values()) {
                out.add(new Button(item(Material.EGG, "New " + type.key(), "Adds another boss that fights like the " + type.key() + ", with its own name, drops and numbers."),
                    t -> create(this, gui.plugin.bundled(file).getConfigurationSection(type.key()), type.key())));
            }
            out.add(new Button(item(Material.COMPARATOR, "General settings", "Timing, spawn distance, boss rules, protection and loot rules."), t -> new Group(this, Editor.CONFIG, "").open()));
            out.add(new Button(item(Material.WRITABLE_BOOK, "Messages", "Every text players see."), t -> new Group(this, Editor.MESSAGES, "").open()));
            Boss live = gui.plugin.manager().boss();
            if (live != null) {
                out.add(new Button(item(Material.TNT, "Remove the current boss", live.def().id() + " at " + live.where() + ". Nobody gets loot.", "Shift + right click to remove it"), t -> {
                    if (t != ClickType.SHIFT_RIGHT) return;
                    player.performCommand("bosses kill");
                    redraw();
                }));
            }
            return out;
        }
    }

    /** What the main page goes back to: nothing. */
    private static final class Root extends Page {

        Root(Gui gui, Player player) {
            super(gui, player, null, "");
        }

        @Override
        List<Button> buttons() {
            player.closeInventory();
            return null;
        }
    }

    private static Material head(String type) {
        return switch (type) {
            case "minotaur" -> Material.GOLDEN_AXE;
            case "yeti" -> Material.BLUE_ICE;
            default -> Material.MOSSY_COBBLESTONE;
        };
    }

    private static Component name(Settings page, String id) {
        Component c = styled(String.valueOf(page.value(id + ".name")));
        return c == null ? Component.text(id) : c;
    }

    private static void create(Settings page, ConfigurationSection from, String type) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (String key : from.getKeys(true)) if (!from.isConfigurationSection(key)) values.put(key, from.get(key));
        values.put("type", type);
        page.gui.ask(page, "Type a short id for the new boss in chat, such as ice_king.", null, s -> {
            String id = s.toLowerCase(Locale.ROOT);
            if (!NEW_ID.matcher(id).matches()) return "Use only a-z, 0-9, _ and -, starting with a letter.";
            return page.change(id + ".type", y -> {
                if (y.getKeys(false).stream().anyMatch(id::equalsIgnoreCase)) throw new IllegalStateException("There is already a boss with that id.");
                values.forEach((k, v) -> y.set(id + "." + k, v));
            });
        });
    }

    static final class BossPage extends Settings {

        private final String id;

        BossPage(Page back, String id) {
            super(back, Editor.BOSSES, pretty(id));
            this.id = id;
        }

        @Override
        List<Button> settings() {
            if (!yml.isConfigurationSection(id)) return null;
            String type = Editor.type(yml, id);
            ConfigurationSection def = java.util.Objects.requireNonNull(gui.plugin.bundled(file).getConfigurationSection(type));
            List<Button> out = new ArrayList<>();
            for (String key : def.getKeys(false)) if (!key.equals("attacks") && !key.equals("loot")) out.add(setting(id + "." + key));
            for (String attack : java.util.Objects.requireNonNull(def.getConfigurationSection("attacks")).getKeys(false)) out.add(setting(id + ".attacks." + attack));
            out.add(new Button(item(Material.CHEST, "Drops", "What players can get. " + list(id + ".loot").size() + " now."), t -> new Drops(this, id + ".loot").open()));
            out.add(new Button(item(Material.WRITABLE_BOOK, "Own messages", "Different spawn, defeat and leave texts for this boss only."), t -> new OwnMessages(this, id).open()));
            out.add(new Button(item(Material.ENDER_PEARL, "Spawn it here", "Closes the menu and spawns it where you stand."), t -> {
                player.closeInventory();
                player.performCommand("bosses spawn " + id + " here");
            }));
            out.add(new Button(item(Material.EGG, "Copy this boss", "Makes a new boss with the same settings."), t -> create(this, yml.getConfigurationSection(id), type)));
            out.add(new Button(item(Material.TNT, "Delete this boss", "Removes it from bosses.yml.", "Shift + right click to delete it"), t -> {
                if (t == ClickType.SHIFT_RIGHT) delete();
            }));
            return out;
        }

        private void delete() {
            Boss live = gui.plugin.manager().boss();
            if (live != null && live.def().id().equalsIgnoreCase(id)) done("This boss is alive right now. Remove it first.");
            else {
                done(change(id, y -> {
                    if (y.getKeys(false).size() < 2) throw new IllegalStateException("This is the last boss. Turn it off instead.");
                    y.set(id, null);
                }));
            }
        }
    }

    static final class OwnMessages extends Settings {

        private final String id;

        OwnMessages(Page back, String id) {
            super(back, Editor.MESSAGES, pretty(id) + ": own messages");
            this.id = id;
        }

        @Override
        List<Button> settings() {
            ConfigurationSection all = yml.getConfigurationSection("per-boss");
            String key = all == null ? null : all.getKeys(false).stream().filter(id::equalsIgnoreCase).findFirst().orElse(null);
            String path = "per-boss." + (key == null ? id.toLowerCase(Locale.ROOT) : key) + ".";
            return List.of(setting(path + "spawn"), setting(path + "defeated"), setting(path + "left"));
        }
    }

    // ------------------------------------------------------------------ lists

    /** Switches entries of a list on and off. */
    private abstract static class Choices extends Settings {

        final String path;

        Choices(Settings back, String path, String title) {
            super(back, back.file, title);
            this.path = path;
        }

        /** Entries that are possible besides those already in the list. */
        abstract List<String> known();

        abstract String full(Object entry);

        @Override
        final List<Button> settings() {
            List<String> chosen = list(path).stream().map(this::full).toList();
            List<String> all = new ArrayList<>(known());
            chosen.stream().filter(c -> !all.contains(c)).forEach(all::add);
            return all.stream().map(name -> {
                boolean on = chosen.contains(name);
                String shown = name.startsWith("minecraft:") ? name.substring(10) : name;
                return new Button(item(on ? Material.LIME_DYE : Material.GRAY_DYE, pretty(shown), on ? "Chosen. Click to remove it." : "Click to add it."), t ->
                    done(change(path, y -> {
                        List<Object> list = new ArrayList<>(y.getList(path, list(path)));
                        if (on) list.removeIf(o -> full(o).equals(name));
                        else if (list.stream().noneMatch(o -> full(o).equals(name))) list.add(shown);
                        y.set(path, list);
                    })));
            }).toList();
        }
    }

    private static final class Worlds extends Choices {

        Worlds(Settings back, String path) {
            super(back, path, "Worlds (none = all)");
        }

        @Override
        List<String> known() {
            return Bukkit.getWorlds().stream().filter(w -> w.getEnvironment() == World.Environment.NORMAL).map(World::getName).toList();
        }

        @Override
        String full(Object entry) {
            return String.valueOf(entry);
        }
    }

    private static final class Biomes extends Choices {

        Biomes(Settings back, String path) {
            super(back, path, "Biomes");
        }

        @Override
        List<String> known() {
            return RegistryAccess.registryAccess().getRegistry(RegistryKey.BIOME).keyStream().map(NamespacedKey::asString).sorted().toList();
        }

        @Override
        String full(Object entry) {
            NamespacedKey key = NamespacedKey.fromString(String.valueOf(entry).toLowerCase(Locale.ROOT));
            return key == null ? String.valueOf(entry) : key.asString();
        }
    }

    // ------------------------------------------------------------------ drops

    /** The text that makes this item again. */
    private static String itemText(ItemStack item) {
        String text = item.getType().getKey().getKey() + (item.hasItemMeta() ? item.getItemMeta().getAsComponentString() : "");
        if (text.endsWith("[]")) text = text.substring(0, text.length() - 2);
        try {
            if (LootEntry.vanilla(text).isSimilar(item)) return text;
        } catch (IllegalArgumentException e) {
            // same answer
        }
        return null;
    }

    private static Map<String, Object> drop(String type, String value, String amount) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", type);
        m.put(type.equals("command") ? "command" : "item", value);
        m.put("amount", amount);
        m.put("chance", 100);
        return m;
    }

    private static LootEntry parsed(Object raw) {
        try {
            return LootEntry.parse(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static ItemStack dropIcon(Object raw, String... controls) {
        LootEntry e = parsed(raw);
        if (e == null) return Page.item(Material.BARRIER, "Broken entry", String.valueOf(raw), "This one is skipped.");
        List<Component> lore = new ArrayList<>();
        if (e.type() != LootEntry.Type.ITEM) lore.addAll(Page.wrap(e.value(), NamedTextColor.WHITE));
        lore.add(Component.text("Amount: " + (e.min() == e.max() ? e.min() : e.min() + "-" + e.max()), NamedTextColor.WHITE));
        lore.add(Component.text("Chance: " + trim(e.chance()) + "%", NamedTextColor.WHITE));
        for (String c : controls) lore.add(Component.text(c, NamedTextColor.YELLOW));
        return switch (e.type()) {
            case ITEM -> Page.dress(LootEntry.vanilla(e.value()), null, lore);
            case COMMAND -> Page.item(Material.COMMAND_BLOCK, Component.text("Command", NamedTextColor.GOLD), lore);
            case CRAFTENGINE -> Page.item(Material.CRAFTING_TABLE, Component.text("CraftEngine item", NamedTextColor.GOLD), lore);
        };
    }

    static final class Drops extends Settings {

        private final String path;

        Drops(Settings back, String path) {
            super(back, back.file, "Drops: click your items to add");
            this.path = path;
        }

        @Override
        List<Button> settings() {
            List<Button> out = new ArrayList<>();
            List<Object> all = list(path);
            for (int i = 0; i < all.size(); i++) {
                int index = i;
                Object raw = all.get(i);
                out.add(new Button(dropIcon(raw, "Click to change", "Shift + right click: remove"), t -> {
                    if (t == ClickType.SHIFT_RIGHT) done(replace(this, path, index, raw, null));
                    else if (parsed(raw) != null) new Drop(this, path, index, raw).open();
                }));
            }
            out.add(new Button(item(Material.HOPPER, "Add an item", "Click any item in your own inventory below. You keep it. Enchantments and names are copied."), null));
            out.add(new Button(item(Material.COMMAND_BLOCK, "Add a command", "Runs from the console for the player, such as money or a crate key."), t ->
                gui.ask(this, "Type the command in chat without /. %player% becomes the player's name.", null, s -> add(drop("command", s, "1")))));
            out.add(new Button(item(Material.CRAFTING_TABLE, "Add a CraftEngine item", "Needs the CraftEngine plugin."), t ->
                gui.ask(this, "Type the CraftEngine item id in chat, such as default:topaz.", null, s -> add(drop("craftengine", s, "1")))));
            return out;
        }

        private String add(Map<String, Object> entry) {
            return change(path, y -> {
                List<Object> list = new ArrayList<>(y.getList(path, list(path)));
                list.add(entry);
                y.set(path, list);
            });
        }

        @Override
        void ownItem(ItemStack item) {
            if (yml == null) return;
            String text = itemText(item);
            done(text == null ? "This item can't be saved as a drop." : add(drop("item", text, String.valueOf(item.getAmount()))));
        }
    }

    /** Puts a new entry in place of an old one, unless someone else changed the list meanwhile. */
    private static String replace(Settings page, String path, int index, Object old, Object fresh) {
        return page.change(path, y -> {
            List<Object> list = new ArrayList<>(y.getList(path, page.list(path)));
            if (index >= list.size() || !list.get(index).equals(old)) throw new IllegalStateException("The drops were changed meanwhile. Look again.");
            if (fresh == null) list.remove(index);
            else list.set(index, fresh);
            y.set(path, list);
        });
    }

    static final class Drop extends Settings {

        private final String path;
        private final int index;
        private Object raw;

        Drop(Settings back, String path, int index, Object raw) {
            super(back, back.file, "Drop: click your item to swap");
            this.path = path;
            this.index = index;
            this.raw = raw;
        }

        private String update(UnaryOperator<Map<String, Object>> edit) {
            Map<String, Object> fresh = new LinkedHashMap<>();
            ((Map<?, ?>) raw).forEach((k, v) -> fresh.put(String.valueOf(k), v));
            String problem = replace(this, path, index, raw, edit.apply(fresh));
            if (problem == null) raw = fresh;
            return problem;
        }

        private String put(String key, Object value) {
            return update(m -> {
                m.put(key, value);
                return m;
            });
        }

        private String amount(int min, int max) {
            return put("amount", min == max ? String.valueOf(min) : min + "-" + max);
        }

        private static int by(ClickType t) {
            return switch (t) {
                case LEFT -> 1;
                case RIGHT -> -1;
                case SHIFT_LEFT -> 10;
                case SHIFT_RIGHT -> -10;
                default -> 0;
            };
        }

        @Override
        List<Button> settings() {
            List<Object> all = list(path);
            LootEntry e = parsed(raw);
            if (e == null || index >= all.size() || !all.get(index).equals(raw)) return null; // changed by someone else
            List<Button> out = new ArrayList<>();
            boolean item = e.type() == LootEntry.Type.ITEM;
            String key = e.type() == LootEntry.Type.COMMAND ? "command" : "item";
            out.add(new Button(dropIcon(raw, item ? "Click an item below to swap it" : "Click to type a new one"), item ? null : t ->
                gui.ask(this, "Type the new " + (key.equals("command") ? "command" : "item id") + " in chat.", e.value(), s -> put(key, s))));
            String[] how = {"Left / right click: +1 / -1", "With shift: +10 / -10", "Q: type it"};
            Click typed = t -> gui.ask(this, "Type the amount in chat, such as 3 or 2-5.", null, s -> put("amount", s));
            out.add(new Button(item(Material.IRON_NUGGET, "Smallest amount: " + e.min(), how), t -> {
                if (t == ClickType.DROP) typed.on(t);
                else if (by(t) != 0) done(amount(Math.max(1, e.min() + by(t)), Math.max(e.max(), e.min() + by(t))));
            }));
            out.add(new Button(item(Material.IRON_INGOT, "Largest amount: " + e.max(), how), t -> {
                if (t == ClickType.DROP) typed.on(t);
                else if (by(t) != 0) done(amount(Math.min(e.min(), Math.max(1, e.max() + by(t))), Math.max(1, e.max() + by(t))));
            }));
            out.add(new Button(item(Material.RABBIT_FOOT, "Chance: " + trim(e.chance()) + "%", how), t -> {
                if (t == ClickType.DROP) {
                    gui.ask(this, "Type the chance in chat, from 0 to 100.", null, s -> {
                        try {
                            double d = Double.parseDouble(s.replace(',', '.').replace("%", "").trim());
                            return Double.isFinite(d) ? put("chance", d) : "That is not a number.";
                        } catch (NumberFormatException x) {
                            return "That is not a number.";
                        }
                    });
                } else if (by(t) != 0) done(put("chance", Math.max(0, Math.min(100, e.chance() + by(t)))));
            }));
            out.add(new Button(item(Material.TNT, "Remove this drop", "Shift + right click to remove it"), t -> {
                if (t == ClickType.SHIFT_RIGHT) done(replace(this, path, index, raw, null));
            }));
            return out;
        }

        @Override
        void ownItem(ItemStack item) {
            LootEntry e = parsed(raw);
            if (yml == null || e == null || e.type() != LootEntry.Type.ITEM) return;
            String text = itemText(item);
            done(text == null ? "This item can't be saved as a drop." : put("item", text));
        }
    }
}
