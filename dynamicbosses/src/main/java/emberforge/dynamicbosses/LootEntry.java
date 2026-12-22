package emberforge.dynamicbosses;

import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** One line of a boss's loot list. */
record LootEntry(Type type, String value, int min, int max, double chance) {

    enum Type { ITEM, COMMAND, CRAFTENGINE }

    static List<LootEntry> read(Section boss) {
        List<LootEntry> out = new ArrayList<>();
        for (Object o : boss.list("loot")) {
            try {
                out.add(parse(o));
            } catch (IllegalArgumentException e) {
                boss.skipped("loot", o, e.getMessage());
            }
        }
        return List.copyOf(out);
    }

    private static LootEntry parse(Object o) {
        if (!(o instanceof Map<?, ?> m)) throw new IllegalArgumentException("expected {type: ..., ...}");
        Type type;
        try {
            type = Type.valueOf(String.valueOf(m.get("type")).toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("type must be item, command or craftengine");
        }
        Object raw = m.get(type == Type.COMMAND ? "command" : "item");
        String value = raw == null ? "" : String.valueOf(raw).trim();
        if (value.isEmpty()) throw new IllegalArgumentException(type == Type.COMMAND ? "command is missing" : "item is missing");
        if (type == Type.COMMAND && value.startsWith("/")) value = value.substring(1);
        if (type == Type.ITEM) vanilla(value); // throws when unknown

        int min = 1, max = 1;
        Object amount = m.get("amount");
        if (amount != null) {
            String[] parts = String.valueOf(amount).split("-", 2);
            try {
                min = Integer.parseInt(parts[0].trim());
                max = parts.length == 2 ? Integer.parseInt(parts[1].trim()) : min;
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("amount must look like 3 or 2-5");
            }
            if (min < 1 || max < min || max > 2304) throw new IllegalArgumentException("amount must be 1 to 2304, smallest first");
        }
        double chance = 100;
        Object c = m.get("chance");
        if (c != null) {
            if (!(c instanceof Number n) || n.doubleValue() < 0 || n.doubleValue() > 100) throw new IllegalArgumentException("chance must be 0 to 100");
            chance = n.doubleValue();
        }
        return new LootEntry(type, value, min, max, chance);
    }

    static ItemStack vanilla(String text) {
        ItemStack item;
        try {
            item = Bukkit.getItemFactory().createItemStack(text);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("unknown item");
        }
        if (item.isEmpty()) throw new IllegalArgumentException("unknown item");
        return item;
    }

    /** More damage dealt means a higher chance and an amount closer to the maximum. */
    int roll(double share, double luck) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (r.nextDouble(100) >= chance * (1 + share * luck)) return 0;
        double pick = Math.min(1, Math.max(r.nextDouble(), r.nextDouble() * (1 + share)));
        return min + (int) Math.min(max - min, Math.floor(pick * (max - min + 1)));
    }
}
