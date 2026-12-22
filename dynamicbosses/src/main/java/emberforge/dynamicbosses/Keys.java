package emberforge.dynamicbosses;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Color;
import org.bukkit.Keyed;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;

/** Registry lookups by key, so a name missing on some version costs an effect and not the plugin. */
final class Keys {

    private static final Set<String> WARNED = new HashSet<>();
    static Logger log;

    private Keys() {
    }

    /** The first of these keys that exists, or null after one warning. */
    static <T extends Keyed> T find(RegistryKey<T> registry, String... keys) {
        for (String k : keys) {
            NamespacedKey key = NamespacedKey.fromString(k);
            T value = key == null ? null : RegistryAccess.registryAccess().getRegistry(registry).get(key);
            if (value != null) return value;
        }
        if (WARNED.add(registry.key() + List.of(keys).toString())) {
            log.warning("This Minecraft version has no " + registry.key().value() + " named " + String.join(" or ", keys) + ". Skipping it.");
        }
        return null;
    }

    static AttributeInstance attribute(LivingEntity e, String key) {
        Attribute a = find(RegistryKey.ATTRIBUTE, key);
        return a == null ? null : e.getAttribute(a);
    }

    static void setAttribute(LivingEntity e, String key, double value) {
        AttributeInstance a = attribute(e, key);
        if (a == null) return;
        for (AttributeModifier m : List.copyOf(a.getModifiers())) a.removeModifier(m); // e.g. random zombie bonuses
        a.setBaseValue(value);
    }

    static void sound(Location at, float volume, float pitch, String... keys) {
        var sound = find(RegistryKey.SOUND_EVENT, keys);
        if (sound == null) return;
        Key key = RegistryAccess.registryAccess().getRegistry(RegistryKey.SOUND_EVENT).getKey(sound);
        if (key != null) at.getWorld().playSound(Sound.sound(key, Sound.Source.HOSTILE, volume, pitch), at.getX(), at.getY(), at.getZ());
    }

    /** A sound from the settings: "none", a Minecraft sound, or one from a resource pack. */
    static void sound(Location at, float volume, float pitch, String name) {
        if (name.equals("none")) return;
        at.getWorld().playSound(Sound.sound(Key.key(name), Sound.Source.HOSTILE, volume, pitch), at.getX(), at.getY(), at.getZ());
    }

    /** Menu feedback only this player hears. */
    static void click(Player p, String name) {
        p.playSound(Sound.sound(Key.key(name), Sound.Source.MASTER, 0.5f, 1));
    }

    static void particle(Location at, int count, double spread, double speed, String... keys) {
        Particle p = find(RegistryKey.PARTICLE_TYPE, keys);
        if (p != null && p.getDataType() == Void.class) at.getWorld().spawnParticle(p, at, count, spread, spread / 2, spread, speed);
    }

    static void dust(World w, double x, double y, double z, Color color) {
        Particle p = find(RegistryKey.PARTICLE_TYPE, "dust");
        if (p != null && p.getDataType() == Particle.DustOptions.class) {
            w.spawnParticle(p, x, y, z, 1, 0, 0, 0, 0, new Particle.DustOptions(color, 1.8f));
        }
    }

    static void blockBurst(Location at, BlockData data, int count, double spread) {
        Particle p = find(RegistryKey.PARTICLE_TYPE, "block");
        if (p != null && p.getDataType() == BlockData.class) at.getWorld().spawnParticle(p, at, count, spread, 0.2, spread, 0, data);
    }
}
