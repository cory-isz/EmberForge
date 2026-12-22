package emberforge.dynamicbosses;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.logging.Level;

public final class DynamicBosses extends JavaPlugin {

    private static final List<String> MODELS = List.of("db_golem.bbmodel", "db_minotaur.bbmodel", "db_yeti.bbmodel");

    private final Packs packs = new Packs();
    private NamespacedKey bossKey;
    private Settings settings;
    private Messages messages;
    private Map<String, BossDef> bosses = Map.of();
    private Protection protection;
    private ModelView view = ModelView.VANILLA;
    private Store store;
    private BossManager manager;
    private Loot loot;
    private Gui gui;

    /** Runs before BetterModel starts, so the models are in its first resource pack. */
    @Override
    public void onLoad() {
        if (Bukkit.getPluginManager().getPlugin("BetterModel") == null) return;
        Path dir = getDataFolder().toPath().resolveSibling("BetterModel").resolve("models");
        try {
            Files.createDirectories(dir);
            for (String name : MODELS) {
                if (Files.exists(dir.resolve(name))) continue;
                try (InputStream in = getResource("models/" + name)) {
                    if (in != null) Files.copy(in, dir.resolve(name));
                }
            }
        } catch (IOException e) {
            getLogger().log(Level.WARNING, "Could not copy the models to " + dir + ". Copy them by hand from the jar.", e);
        }
    }

    @Override
    public void onEnable() {
        Keys.log = getLogger();
        bossKey = new NamespacedKey(this, "boss");
        store = new Store(getDataFolder().toPath().resolve("data.yml"), getLogger());
        store.load();
        manager = new BossManager(this, store);
        loot = new Loot(this, store);
        reload();
        view = findView();
        getLogger().info("Bosses: " + String.join(", ", bosses.keySet()) + ". Models: " + (view == ModelView.VANILLA ? "vanilla mobs" : "BetterModel")
            + ". Protection: " + protection.describe() + ".");
        manager.restore();

        getServer().getPluginManager().registerEvents(new BossListener(this), this);
        gui = new Gui(this);
        getServer().getPluginManager().registerEvents(gui, this);
        BossCommand command = new BossCommand(this);
        var bossesCommand = java.util.Objects.requireNonNull(getCommand("bosses"));
        bossesCommand.setExecutor(command);
        bossesCommand.setTabCompleter(command);
        Bukkit.getOnlinePlayers().forEach(p -> packs.update(p, p.getResourcePackStatus()));
        Bukkit.getScheduler().runTaskTimer(this, manager::tick, 1, 1);
    }

    private ModelView findView() {
        if (!Bukkit.getPluginManager().isPluginEnabled("BetterModel")) return ModelView.VANILLA;
        try {
            return new SafeView(new BetterModelView(this), getLogger());
        } catch (LinkageError | RuntimeException e) {
            getLogger().log(Level.WARNING, "This BetterModel version doesn't work with DynamicBosses. Using vanilla mobs.", e);
            return ModelView.VANILLA;
        }
    }

    @Override
    public void onDisable() {
        if (gui != null) gui.closeAll();
        if (manager != null) manager.shutdown();
        view.shutdown();
        if (store != null) store.close();
    }

    /** @return the problems found, which are also printed */
    List<String> reload() {
        List<String> problems = new ArrayList<>();
        Consumer<String> warn = m -> {
            problems.add(m);
            getLogger().warning(m);
        };
        YamlConfiguration config = read("config.yml", settings == null, warn);
        if (config != null) settings = settings(config, warn);
        YamlConfiguration list = read("bosses.yml", bosses.isEmpty(), warn);
        if (list != null) bosses = bosses(list, warn);
        if (bosses.isEmpty()) warn.accept("bosses.yml has no enabled boss, so none will appear.");
        YamlConfiguration texts = read("messages.yml", messages == null, warn);
        if (texts != null) messages = messages(texts, warn);
        protection = new Protection(getLogger(), settings);
        manager.redefine();
        return problems;
    }

    private Settings settings(YamlConfiguration yml, Consumer<String> warn) {
        return Settings.read(new Section(yml, bundled("config.yml"), "config.yml ", warn));
    }

    private Map<String, BossDef> bosses(YamlConfiguration yml, Consumer<String> warn) {
        return Collections.unmodifiableMap(BossDef.readAll(yml, bundled("bosses.yml"), warn));
    }

    private Messages messages(YamlConfiguration yml, Consumer<String> warn) {
        return new Messages(yml, bundled("messages.yml"), warn);
    }

    /** What is wrong with a settings file, without using it. */
    Set<String> problems(String file, YamlConfiguration yml) {
        Set<String> out = new LinkedHashSet<>();
        switch (file) {
            case "config.yml" -> settings(yml, out::add);
            case "bosses.yml" -> bosses(yml, out::add);
            default -> messages(yml, out::add);
        }
        return out;
    }

    /** Uses one changed file. A running fight is only touched if the change is about it. */
    void apply(String file, YamlConfiguration yml, boolean touchesFight) {
        Consumer<String> known = m -> { };
        switch (file) {
            case "config.yml" -> {
                settings = settings(yml, known);
                protection = new Protection(getLogger(), settings);
                manager.intervalChanged();
            }
            case "bosses.yml" -> bosses = bosses(yml, known);
            default -> messages = messages(yml, known);
        }
        if (touchesFight) manager.redefine();
    }

    /** @return null if the file is broken and the settings in use should stay */
    private YamlConfiguration read(String name, boolean first, Consumer<String> warn) {
        Path file = getDataFolder().toPath().resolve(name);
        if (!Files.exists(file)) saveResource(name, false);
        YamlConfiguration yml = new YamlConfiguration();
        try {
            yml.loadFromString(Files.readString(file));
            return yml;
        } catch (IOException | InvalidConfigurationException e) {
            String reason = String.valueOf(e.getMessage()).lines().map(String::trim).limit(4).reduce((a, b) -> a + " | " + b).orElse("");
            warn.accept(name + " can't be read, " + (first ? "using all defaults" : "keeping the settings from before") + ". Fix this: " + reason);
            return first ? bundled(name) : null;
        }
    }

    YamlConfiguration bundled(String name) {
        try (InputStream in = getResource(name)) {
            return YamlConfiguration.loadConfiguration(new InputStreamReader(java.util.Objects.requireNonNull(in, name), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    void runNextTick(Runnable task) {
        if (isEnabled()) Bukkit.getScheduler().runTask(this, task);
    }

    NamespacedKey bossKey() {
        return bossKey;
    }

    Settings settings() {
        return settings;
    }

    Messages messages() {
        return messages;
    }

    Map<String, BossDef> bosses() {
        return bosses;
    }

    Protection protection() {
        return protection;
    }

    ModelView view() {
        return view;
    }

    Packs packs() {
        return packs;
    }

    Loot loot() {
        return loot;
    }

    Gui gui() {
        return gui;
    }

    BossManager manager() {
        return manager;
    }
}
