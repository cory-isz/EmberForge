package admingui.panel.essentials;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/** Starts homes, spawn, /back, vanish and the feature switches (see {@link Features}). */
public final class EssentialsModule {
   private static EssentialsModule instance;

   private final EssentialsData data;
   private final Warmup warmup;
   private final HomeService homes;
   private final SpawnService spawn;
   private final BackService back;
   private final VanishService vanish;

   private EssentialsModule(JavaPlugin plugin) {
      Features.init(plugin);
      this.data = new EssentialsData(plugin);
      this.data.load();
      this.warmup = new Warmup(plugin);
      this.homes = new HomeService(plugin, this.data, this.warmup);
      this.spawn = new SpawnService(plugin, this.data, this.warmup);
      this.back = new BackService(plugin, this.warmup);
      this.vanish = new VanishService(plugin, this.data);
   }

   public static EssentialsModule start(JavaPlugin plugin) {
      EssentialsModule module = new EssentialsModule(plugin);
      Bukkit.getPluginManager().registerEvents(new FeatureGate(plugin), plugin);
      Bukkit.getPluginManager().registerEvents(module.warmup, plugin);
      Bukkit.getPluginManager().registerEvents(module.spawn, plugin);
      Bukkit.getPluginManager().registerEvents(module.back, plugin);
      Bukkit.getPluginManager().registerEvents(module.vanish, plugin);
      new EssentialsCommands(module.homes, module.spawn, module.back, module.vanish).register(plugin);
      module.vanish.start();
      instance = module;
      return module;
   }

   public static EssentialsModule get() {
      return instance;
   }

   /** After /agp reload or a feature switch: features may have turned on or off. */
   public void reload() {
      this.vanish.refreshAll();
   }

   public void shutdown() {
      this.warmup.shutdown();
      this.vanish.shutdown();
      if (instance == this) {
         instance = null;
      }
   }

   public HomeService homes() {
      return this.homes;
   }

   public SpawnService spawn() {
      return this.spawn;
   }

   public BackService back() {
      return this.back;
   }

   public VanishService vanish() {
      return this.vanish;
   }
}
