package emberforge.dynamicbosses;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** Shapes and pushes shared by the attacks. The shapes also warn players who don't have the pack. */
final class Effects {

    private Effects() {
    }

    /** The edge of a circle, or of an arc centred on {@code facing}. */
    static void outline(Location c, double radius, double arc, Vector facing, Color color) {
        double middle = arc >= 360 ? 0 : Math.atan2(facing.getZ(), facing.getX());
        double span = Math.toRadians(Math.min(360, arc));
        int points = (int) Math.max(8, Math.min(72, radius * span * 1.6));
        for (int i = 0; i < points; i++) {
            double a = middle - span / 2 + span * i / points;
            Keys.dust(c.getWorld(), c.getX() + Math.cos(a) * radius, c.getY() + 0.2, c.getZ() + Math.sin(a) * radius, color);
        }
        if (arc < 360) {
            for (int side = -1; side <= 1; side += 2) line(c, new Vector(Math.cos(middle + side * span / 2), 0, Math.sin(middle + side * span / 2)), radius, color);
        }
    }

    static void line(Location from, Vector direction, double length, Color color) {
        for (double d = 1; d <= length; d += 0.7) {
            Keys.dust(from.getWorld(), from.getX() + direction.getX() * d, from.getY() + 0.2, from.getZ() + direction.getZ() * d, color);
        }
    }

    /** Pushes a player away from a point. */
    static void push(Player p, Location from, double away, double up) {
        Vector v = p.getLocation().toVector().subtract(from.toVector()).setY(0);
        if (v.lengthSquared() < 0.01) v = new Vector(0, 0, 1);
        p.setVelocity(v.normalize().multiply(away).setY(up));
    }

    static void impact(Location at, double spread) {
        Keys.blockBurst(at, at.clone().subtract(0, 0.5, 0).getBlock().getBlockData(), 60, spread);
        Keys.particle(at, 3, spread / 2, 0, "explosion");
    }
}
