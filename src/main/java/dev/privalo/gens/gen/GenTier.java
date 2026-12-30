package dev.privalo.gens.gen;

import org.bukkit.Material;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * One generator tier as configured in gens.yml (or generators/*.yml).
 *
 * @param number       progression order (1..n); "next tier" is the one with the following number
 * @param intervalMs   time between two generations, in milliseconds
 * @param upgradeCost  money to upgrade a placed generator of this tier to the next one
 * @param repairCost   money to repair it when corrupted (negative = derived from config)
 */
public record GenTier(String id, int number, String name, Material block, long intervalMs, double price,
                      double upgradeCost, double repairCost, String permission, boolean buyable,
                      List<GenDrop> drops, double totalWeight, List<String> description) {

    /** Weighted random drop (never null: tiers without drops are rejected when loading). */
    public GenDrop roll() {
        double pick = ThreadLocalRandom.current().nextDouble(totalWeight);
        for (GenDrop drop : drops) {
            pick -= drop.weight();
            if (pick < 0) {
                return drop;
            }
        }
        return drops.get(drops.size() - 1);
    }

    public GenDrop drop(String dropId) {
        for (GenDrop drop : drops) {
            if (drop.id().equals(dropId)) {
                return drop;
            }
        }
        return null;
    }

    /** Chance of a drop in percent, for menus. */
    public double chance(GenDrop drop) {
        return totalWeight <= 0 ? 0 : drop.weight() * 100.0 / totalWeight;
    }

    /** Expected money per generation (average item value), used for the top and menus. */
    public double expectedValue() {
        double sum = 0;
        for (GenDrop drop : drops) {
            sum += drop.weight() * drop.value() * (drop.hasItem() ? drop.averageAmount() : 0);
        }
        return totalWeight <= 0 ? 0 : sum / totalWeight;
    }
}
