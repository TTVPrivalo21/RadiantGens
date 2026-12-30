package dev.privalo.gens.util;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Map;

/** Gives items to a player; whatever does not fit is dropped at their feet. */
public final class Inventories {

    private Inventories() {
        throw new AssertionError("Clase de utilidades: no se instancia");
    }

    /** Returns true when everything fit in the inventory. */
    public static boolean give(Player player, ItemStack item) {
        if (item == null || item.getType().isAir() || item.getAmount() <= 0) {
            return true;
        }
        Map<Integer, ItemStack> rest = player.getInventory().addItem(item);
        for (ItemStack left : rest.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), left);
        }
        return rest.isEmpty();
    }

    /** Gives {@code amount} copies of a template, split in max-size stacks. */
    public static boolean give(Player player, ItemStack template, long amount) {
        boolean fit = true;
        long left = amount;
        int max = Math.max(1, template.getMaxStackSize());
        while (left > 0) {
            ItemStack stack = template.clone();
            int now = (int) Math.min(max, left);
            stack.setAmount(now);
            fit &= give(player, stack);
            left -= now;
        }
        return fit;
    }
}
