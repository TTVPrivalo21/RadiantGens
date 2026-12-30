package dev.privalo.gens.hoe;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/** Progress of one harvester hoe, read from / written to its PersistentDataContainer. */
public final class HoeData {

    UUID owner;
    String ownerName;
    int level;
    double xp;
    long harvested;
    long tokens;
    int prestige;
    final Map<HoeEnchant, Integer> enchants = new EnumMap<>(HoeEnchant.class);

    HoeData(UUID owner, String ownerName) {
        this.owner = owner;
        this.ownerName = ownerName;
        this.level = 1;
    }

    public UUID owner() {
        return owner;
    }

    public String ownerName() {
        return ownerName;
    }

    public int level() {
        return level;
    }

    public double xp() {
        return xp;
    }

    public long harvested() {
        return harvested;
    }

    /** Tokens found with this hoe over its lifetime. */
    public long tokens() {
        return tokens;
    }

    public int prestige() {
        return prestige;
    }

    public int enchant(HoeEnchant enchant) {
        return enchants.getOrDefault(enchant, 0);
    }

    void setEnchant(HoeEnchant enchant, int level) {
        if (level <= 0) {
            enchants.remove(enchant);
        } else {
            enchants.put(enchant, level);
        }
    }
}
