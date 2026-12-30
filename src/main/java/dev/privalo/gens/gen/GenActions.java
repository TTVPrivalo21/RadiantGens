package dev.privalo.gens.gen;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.data.Setting;
import dev.privalo.gens.util.Fx;
import dev.privalo.gens.util.Inventories;
import dev.privalo.gens.util.Text;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Player actions on generators shared by the world listener and the menus. */
public final class GenActions {

    private final RadiantGens plugin;

    public GenActions(RadiantGens plugin) {
        this.plugin = plugin;
    }

    /** Owner or admin, and the generator is still the one registered at its block (anti-dupe). */
    public boolean canManage(Player player, Generator gen) {
        return plugin.generators().valid(gen)
                && (gen.owner().equals(player.getUniqueId()) || player.hasPermission("radiantgens.admin"));
    }

    private boolean pay(Player player, double cost) {
        if (cost <= 0 || player.hasPermission("radiantgens.bypass.cost")) {
            return true;
        }
        if (!plugin.vault().available()) {
            plugin.msg().send(player, "no-economy");
            return false;
        }
        if (!plugin.vault().withdraw(player, cost)) {
            plugin.msg().send(player, "not-enough-money", "cost", GenerationTask.money(plugin, cost));
            return false;
        }
        return true;
    }

    /** Raises the internal level of a generator (faster production inside the same tier). */
    public boolean upgradeLevel(Player player, Generator gen) {
        if (!canManage(player, gen) || gen.tier() == null) {
            return false;
        }
        if (gen.corrupted()) {
            plugin.msg().send(player, "gen-corrupted-blocked");
            return false;
        }
        int max = plugin.generators().maxLevel();
        if (gen.level() >= max) {
            plugin.msg().send(player, "gen-level-max", "max", String.valueOf(max));
            return false;
        }
        double cost = plugin.generators().levelCost(gen);
        if (!pay(player, cost)) {
            return false;
        }
        plugin.generators().setLevel(gen, gen.level() + 1);
        plugin.msg().send(player, "gen-level-up", "level", String.valueOf(gen.level()), "max", String.valueOf(max),
                "cost", GenerationTask.money(plugin, cost),
                "speed", Text.number((plugin.generators().levelSpeed(gen.level()) - 1) * 100));
        sound(player, "upgrade");
        return true;
    }

    /** Delivery modes enabled in generators.delivery.allowed-modes (AUTO always included). */
    public List<GenMode> allowedModes() {
        List<GenMode> modes = new ArrayList<>();
        modes.add(GenMode.AUTO);
        for (String name : plugin.getConfig().getStringList("generators.delivery.allowed-modes")) {
            GenMode mode = GenMode.parse(name);
            if (!modes.contains(mode)) {
                modes.add(mode);
            }
        }
        return modes;
    }

    /** Switches to the next allowed delivery mode; returns the new mode (or null when not allowed). */
    public GenMode cycleMode(Player player, Generator gen) {
        if (!canManage(player, gen)) {
            return null;
        }
        List<GenMode> modes = allowedModes();
        GenMode next = modes.get((modes.indexOf(gen.mode()) + 1) % modes.size());
        plugin.generators().setMode(gen, next);
        plugin.msg().send(player, "gen-mode", "mode", plugin.guiText("modes." + next.key() + ".name"));
        sound(player, "collect");
        return next;
    }

    /**
     * Picks a generator up into the player's inventory. Anti-dupe: the generator must still be the registered one,
     * it is unregistered BEFORE the block is removed and the item given, and the item keeps its internal level.
     */
    public boolean pickup(Player player, Generator gen) {
        if (!canManage(player, gen)) {
            plugin.msg().send(player, "gen-not-owner");
            return false;
        }
        if (gen.corrupted() && !plugin.getConfig().getBoolean("corruption.allow-pickup", false) && !player.hasPermission("radiantgens.admin")) {
            plugin.msg().send(player, "gen-corrupted-pickup");
            return false;
        }
        collect(player, gen);
        GenTier tier = gen.tier();
        int level = gen.level();
        plugin.generators().remove(gen);
        org.bukkit.block.Block block = gen.block();
        if (block != null) {
            block.setType(org.bukkit.Material.AIR);
        }
        if (tier != null) {
            Inventories.give(player, plugin.registry().item(tier, 1, level));
        }
        plugin.msg().send(player, "gen-removed", "tier", tier == null ? gen.tierId() : tier.name(),
                "used", String.valueOf(plugin.generators().count(gen.owner())),
                "max", String.valueOf(plugin.generators().maxSlots(player)));
        sound(player, "pickup");
        return true;
    }

    private void sound(Player player, String key) {
        if (plugin.data().get(player).setting(Setting.SOUNDS)) {
            Fx.sound(player, plugin.getConfig().getString("sounds." + key, ""));
        }
    }

    /** Gives the virtual buffer to the player; returns the number of items collected. */
    public long collect(Player player, Generator gen) {
        if (!canManage(player, gen) || gen.stored().isEmpty()) {
            return 0;
        }
        long total = 0;
        for (Map.Entry<String, Long> entry : gen.stored().entrySet()) {
            GenDrop drop = plugin.registry().dropByKey(entry.getKey());
            if (drop == null || !drop.hasItem()) {
                continue;
            }
            ItemStack template = drop.item();
            Inventories.give(player, template, entry.getValue());
            total += entry.getValue();
        }
        plugin.generators().clearStored(gen);
        if (total > 0) {
            plugin.msg().send(player, "gen-collected", "amount", Text.compact(total));
            sound(player, "collect");
        }
        return total;
    }

    /** Collects every generator of the player; returns the number of items. */
    public long collectAll(Player player) {
        long total = 0;
        for (Generator gen : new ArrayList<>(plugin.generators().owned(player.getUniqueId()))) {
            if (gen.stored().isEmpty()) {
                continue;
            }
            for (Map.Entry<String, Long> entry : gen.stored().entrySet()) {
                GenDrop drop = plugin.registry().dropByKey(entry.getKey());
                if (drop != null && drop.hasItem()) {
                    Inventories.give(player, drop.item(), entry.getValue());
                    total += entry.getValue();
                }
            }
            plugin.generators().clearStored(gen);
        }
        if (total > 0) {
            plugin.msg().send(player, "gen-collected", "amount", Text.compact(total));
            sound(player, "collect");
        } else {
            plugin.msg().send(player, "gen-nothing-stored");
        }
        return total;
    }

    public boolean repair(Player player, Generator gen) {
        if (!canManage(player, gen) || !gen.corrupted() || gen.tier() == null) {
            return false;
        }
        double cost = GenerationTask.repairCost(plugin, gen.tier());
        if (!player.hasPermission("radiantgens.admin") && !pay(player, cost)) {
            return false;
        }
        plugin.generators().setCorrupted(gen, false);
        plugin.msg().send(player, "gen-repaired", "tier", gen.tier().name(), "cost", GenerationTask.money(plugin, cost));
        sound(player, "repair");
        return true;
    }

    /** Repairs every corrupted generator the player can afford; returns how many. */
    public int repairAll(Player player) {
        int repaired = 0;
        double spent = 0;
        boolean admin = player.hasPermission("radiantgens.admin");
        for (Generator gen : plugin.generators().owned(player.getUniqueId())) {
            if (!gen.corrupted() || gen.tier() == null) {
                continue;
            }
            double cost = GenerationTask.repairCost(plugin, gen.tier());
            if (cost > 0 && !admin) {
                if (!plugin.vault().available() || !plugin.vault().withdraw(player, cost)) {
                    break;
                }
                spent += cost;
            }
            plugin.generators().setCorrupted(gen, false);
            repaired++;
        }
        if (repaired > 0) {
            plugin.msg().send(player, "gen-repaired-all", "amount", String.valueOf(repaired), "cost", GenerationTask.money(plugin, spent));
            sound(player, "repair");
        } else {
            plugin.msg().send(player, "gen-repair-none");
        }
        return repaired;
    }

    /** Upgrades one generator to the next tier, paying its upgrade cost. */
    public boolean upgrade(Player player, Generator gen, boolean quiet) {
        GenTier tier = gen.tier();
        if (!canManage(player, gen) || tier == null) {
            return false;
        }
        GenTier next = plugin.registry().next(tier);
        if (next == null) {
            if (!quiet) {
                plugin.msg().send(player, "gen-max-tier");
            }
            return false;
        }
        if (gen.corrupted()) {
            if (!quiet) {
                plugin.msg().send(player, "gen-corrupted-blocked");
            }
            return false;
        }
        if (!next.permission().isEmpty() && !player.hasPermission(next.permission())) {
            if (!quiet) {
                plugin.msg().send(player, "tier-locked", "tier", next.name());
            }
            return false;
        }
        double cost = tier.upgradeCost();
        if (cost > 0) {
            if (!plugin.vault().available()) {
                if (!quiet) {
                    plugin.msg().send(player, "no-economy");
                }
                return false;
            }
            if (!plugin.vault().withdraw(player, cost)) {
                if (!quiet) {
                    plugin.msg().send(player, "not-enough-money", "cost", GenerationTask.money(plugin, cost));
                }
                return false;
            }
        }
        plugin.generators().setTier(gen, next);
        if (!quiet) {
            plugin.msg().send(player, "gen-upgraded", "from", tier.name(), "to", next.name(), "cost", GenerationTask.money(plugin, cost));
            sound(player, "upgrade");
        }
        return true;
    }

    /** Upgrades every generator of one tier (as many as the player can afford). */
    public int upgradeTier(Player player, GenTier tier, int limit) {
        int done = 0;
        for (Generator gen : new ArrayList<>(plugin.generators().owned(player.getUniqueId()))) {
            if (done >= limit) {
                break;
            }
            if (gen.tier() == tier && !gen.corrupted()) {
                if (!upgrade(player, gen, true)) {
                    break;
                }
                done++;
            }
        }
        GenTier next = plugin.registry().next(tier);
        if (done > 0 && next != null) {
            plugin.msg().send(player, "gen-upgraded-many", "amount", String.valueOf(done), "from", tier.name(), "to", next.name());
            sound(player, "upgrade");
        } else if (next == null) {
            plugin.msg().send(player, "gen-max-tier");
        } else {
            // nothing upgraded: retry the first one loudly so the player sees the real reason (money, permission...)
            for (Generator gen : plugin.generators().owned(player.getUniqueId())) {
                if (gen.tier() == tier && !gen.corrupted()) {
                    return upgrade(player, gen, false) ? 1 : 0;
                }
            }
            plugin.msg().send(player, "gen-repair-none");
        }
        return done;
    }

    /** Buys generator items from the shop. */
    public boolean buy(Player player, GenTier tier, int amount) {
        if (!canBuy(player, tier)) {
            plugin.msg().send(player, "tier-locked", "tier", tier.name());
            return false;
        }
        double cost = tier.price() * amount;
        if (cost > 0) {
            if (!plugin.vault().available()) {
                plugin.msg().send(player, "no-economy");
                return false;
            }
            if (!plugin.vault().withdraw(player, cost)) {
                plugin.msg().send(player, "not-enough-money", "cost", GenerationTask.money(plugin, cost));
                return false;
            }
        }
        Inventories.give(player, plugin.registry().item(tier, 1), amount);
        plugin.msg().send(player, "gen-bought", "amount", String.valueOf(amount), "tier", tier.name(),
                "cost", GenerationTask.money(plugin, cost));
        sound(player, "buy");
        return true;
    }

    /** Shop rule: buyable, permission and (with shop.progressive) at most one tier above the best unlocked. */
    public boolean canBuy(Player player, GenTier tier) {
        if (!tier.buyable()) {
            return false;
        }
        if (!tier.permission().isEmpty() && !player.hasPermission(tier.permission())) {
            return false;
        }
        if (!plugin.getConfig().getBoolean("shop.progressive", true) || player.hasPermission("radiantgens.admin")) {
            return true;
        }
        int unlocked = Math.max(plugin.getConfig().getInt("shop.free-tiers", 1), plugin.data().get(player).highestTier());
        return tier.number() <= unlocked + plugin.getConfig().getInt("shop.tiers-ahead", 0);
    }

    /** Lines describing the virtual buffer, for menus. */
    public List<String> storedLines(Generator gen, String format) {
        List<String> lines = new ArrayList<>();
        for (Map.Entry<String, Long> entry : gen.stored().entrySet()) {
            GenDrop drop = plugin.registry().dropByKey(entry.getKey());
            if (drop != null) {
                lines.add(format.replace("%drop%", plugin.registry().dropName(drop)).replace("%amount%", Text.compact(entry.getValue())));
            }
        }
        return lines;
    }
}
