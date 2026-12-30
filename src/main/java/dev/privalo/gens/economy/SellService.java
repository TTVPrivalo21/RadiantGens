package dev.privalo.gens.economy;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.data.PlayerData;
import dev.privalo.gens.data.Setting;
import dev.privalo.gens.gen.GenDrop;
import dev.privalo.gens.util.Fx;
import dev.privalo.gens.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Prices and selling: generator drops use their own value, other items use worth.yml and, when enabled,
 * the sell price of ShopGUIPlus / EssentialsX. The final price is value × personal multiplier × event
 * multiplier × (sellwand multiplier). Auto-sell payouts are batched once per second so Vault is not spammed.
 */
public final class SellService {

    /** Outcome of a sale. */
    public record Sale(int items, double money, double multiplier) {
        public boolean empty() {
            return items <= 0;
        }

        /** The economy refused the payment: nothing was sold. */
        public boolean failed() {
            return items < 0;
        }
    }

    private final RadiantGens plugin;
    private final Map<Material, Double> worth = new EnumMap<>(Material.class);
    private final Map<UUID, double[]> pending = new HashMap<>();
    private final Map<UUID, double[]> summary = new HashMap<>();
    private BukkitTask payer;
    private int secondsToSummary;

    public SellService(RadiantGens plugin) {
        this.plugin = plugin;
    }

    public void load() {
        worth.clear();
        ConfigurationSection section = plugin.worthFile().get().getConfigurationSection("worth");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                Material material = Material.matchMaterial(key.toUpperCase(Locale.ROOT));
                double value = section.getDouble(key, 0);
                if (material == null) {
                    plugin.getLogger().warning("worth.yml: material desconocido '" + key + "'.");
                } else if (value > 0) {
                    worth.put(material, value);
                }
            }
        }
        if (payer != null) {
            payer.cancel();
        }
        secondsToSummary = summaryInterval();
        payer = Bukkit.getScheduler().runTaskTimer(plugin, this::payout, 20L, 20L);
    }

    public void stop() {
        if (payer != null) {
            payer.cancel();
            payer = null;
        }
        payout();
    }

    private int summaryInterval() {
        return (int) Math.max(5, dev.privalo.gens.util.Durations.seconds(plugin.getConfig().getString("auto-sell.summary-interval", "60s"), 60));
    }

    // ── multipliers ──

    /**
     * Every part of a player's sell multiplier: rank bonus (radiantgens.multiplier.&lt;rank&gt;), personal bonus
     * (admin / token shop), hoe prestige bonus (multipliers.prestige-bonus per prestige), the resulting base
     * (1 + bonuses, capped at multipliers.max-total), the active event and the total (base × event).
     */
    public record Breakdown(double rank, double personal, double prestige, double base, double event, double total) {

        /** Total including an extra factor (a sellwand). */
        public double with(double extra) {
            return total * extra;
        }
    }

    public Breakdown breakdown(Player player) {
        double best = 0;
        ConfigurationSection perms = plugin.getConfig().getConfigurationSection("multipliers.permissions");
        if (perms != null) {
            for (String rank : perms.getKeys(false)) {
                if (player.hasPermission("radiantgens.multiplier." + rank.toLowerCase(Locale.ROOT))) {
                    best = Math.max(best, perms.getDouble(rank, 0));
                }
            }
        }
        PlayerData data = plugin.data().get(player);
        double prestige = data.prestige() * Math.max(0, plugin.getConfig().getDouble("multipliers.prestige-bonus", 0.05));
        double max = plugin.getConfig().getDouble("multipliers.max-total", 50);
        double base = Math.min(max, 1 + best + data.multiplier() + prestige);
        double event = plugin.events().sellMultiplier();
        return new Breakdown(best, data.multiplier(), prestige, base, event, base * event);
    }

    /** 1 + rank bonus + personal bonus + prestige bonus (capped). */
    public double personalMultiplier(Player player) {
        return breakdown(player).base();
    }

    /** Multiplier applied to a sale right now (personal × event). */
    public double totalMultiplier(Player player) {
        return breakdown(player).total();
    }

    // ── prices ──

    /** True for RadiantGens items that must never be sold (generators, hoes, sellwands). */
    public boolean protectedItem(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        return pdc.has(plugin.keys().genTier) || pdc.has(plugin.keys().hoe) || pdc.has(plugin.keys().wandTier);
    }

    /** Base value of ONE item of this stack (before multipliers); 0 when unsellable. */
    public double unitValue(Player player, ItemStack item) {
        if (item == null || item.getType().isAir() || protectedItem(item)) {
            return 0;
        }
        GenDrop drop = plugin.registry().dropOf(item);
        if (drop != null) {
            return drop.value();
        }
        ItemMeta meta = item.getItemMeta();
        boolean custom = meta != null && (meta.hasDisplayName() || meta.hasCustomModelData());
        if (custom && !plugin.worthFile().get().getBoolean("sell-renamed-items", false)) {
            return 0;
        }
        Double value = worth.get(item.getType());
        if (value != null) {
            return value;
        }
        if (plugin.worthFile().get().getBoolean("external-shops", true) && plugin.shops().available()) {
            return plugin.shops().price(player, item);
        }
        return 0;
    }

    public double worth(Material material) {
        return worth.getOrDefault(material, 0.0);
    }

    // ── selling ──

    /** Sells every sellable stack of an inventory (slots outside [from, to) are kept). */
    public Sale sellInventory(Player player, Inventory inventory, int from, int to, double extraMultiplier) {
        return sellInventory(player, inventory, from, to, extraMultiplier, true);
    }

    /** Same, choosing whether the generic sell sound plays (sellwands use their own feedback). */
    public Sale sellInventory(Player player, Inventory inventory, int from, int to, double extraMultiplier, boolean sound) {
        if (!plugin.vault().available()) {
            return new Sale(0, 0, 0);
        }
        double multiplier = totalMultiplier(player) * extraMultiplier;
        double money = 0;
        int count = 0;
        List<Integer> sold = new ArrayList<>();
        for (int slot = Math.max(0, from); slot < Math.min(to, inventory.getSize()); slot++) {
            ItemStack item = inventory.getItem(slot);
            double unit = unitValue(player, item);
            if (unit <= 0) {
                continue;
            }
            money += unit * item.getAmount() * multiplier;
            count += item.getAmount();
            sold.add(slot);
        }
        // paid first: when the economy refuses, the items stay where they are
        Sale sale = pay(player, count, money, multiplier, sound);
        if (!sale.empty()) {
            sold.forEach(slot -> inventory.setItem(slot, null));
        }
        return sale;
    }

    /** Sells dropped item entities (sellwand "nearby" mode); every sold entity is removed. */
    public Sale sellEntities(Player player, java.util.Collection<org.bukkit.entity.Item> entities, double extraMultiplier) {
        if (!plugin.vault().available()) {
            return new Sale(0, 0, 0);
        }
        double multiplier = totalMultiplier(player) * extraMultiplier;
        double money = 0;
        int count = 0;
        List<org.bukkit.entity.Item> sold = new ArrayList<>();
        for (org.bukkit.entity.Item entity : entities) {
            if (!entity.isValid() || entity.isDead()) {
                continue;
            }
            ItemStack item = entity.getItemStack();
            double unit = unitValue(player, item);
            if (unit <= 0) {
                continue;
            }
            money += unit * item.getAmount() * multiplier;
            count += item.getAmount();
            sold.add(entity);
        }
        Sale sale = pay(player, count, money, multiplier, false);
        if (!sale.empty()) {
            sold.forEach(org.bukkit.entity.Item::remove);
        }
        return sale;
    }

    /** Sells the stack in the main hand. */
    public Sale sellHand(Player player) {
        if (!plugin.vault().available()) {
            return new Sale(0, 0, 0);
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        double unit = unitValue(player, hand);
        if (unit <= 0) {
            return new Sale(0, 0, totalMultiplier(player));
        }
        double multiplier = totalMultiplier(player);
        int amount = hand.getAmount();
        Sale sale = pay(player, amount, unit * amount * multiplier, multiplier, true);
        if (!sale.empty()) {
            player.getInventory().setItemInMainHand(null);
        }
        return sale;
    }

    /** Value of items sold without an inventory (auto-sell of hoe drops and generator drops). */
    public double autoSellValue(Player player, ItemStack item) {
        return unitValue(player, item) * item.getAmount() * totalMultiplier(player);
    }

    private Sale pay(Player player, int count, double money, double multiplier, boolean sound) {
        if (count <= 0) {
            return new Sale(0, 0, multiplier);
        }
        double rounded = Math.round(money * 100.0) / 100.0;
        if (rounded > 0 && !plugin.vault().deposit(player, rounded)) {
            plugin.getLogger().warning("La economía rechazó el pago de " + rounded + " a " + player.getName() + "; no se vendió nada.");
            return new Sale(-1, 0, multiplier);
        }
        PlayerData data = plugin.data().get(player);
        data.addSold(rounded);
        if (sound && data.setting(Setting.SOUNDS)) {
            Fx.sound(player, plugin.getConfig().getString("sounds.sell", ""));
        }
        return new Sale(count, rounded, multiplier);
    }

    /** Queues money for an online player (generator/hoe auto-sell), paid in the next second. */
    public void queue(UUID uuid, double money, int items) {
        if (money <= 0) {
            return;
        }
        double[] entry = pending.computeIfAbsent(uuid, k -> new double[2]);
        entry[0] += money;
        entry[1] += items;
    }

    /** Pays what is queued for a player who is leaving, before their data is saved. */
    public void flush(Player player) {
        double[] entry = pending.get(player.getUniqueId());
        if (entry != null && deposit(player, entry)) {
            pending.remove(player.getUniqueId());
        }
        summary.remove(player.getUniqueId());
    }

    /** False when the economy did not take the money: it stays queued and is tried again. */
    private boolean deposit(Player player, double[] entry) {
        double money = Math.round(entry[0] * 100.0) / 100.0;
        if (!plugin.vault().available() || (money > 0 && !plugin.vault().deposit(player, money))) {
            return false;
        }
        plugin.data().get(player).addSold(money);
        double[] sum = summary.computeIfAbsent(player.getUniqueId(), k -> new double[2]);
        sum[0] += money;
        sum[1] += entry[1];
        return true;
    }

    private void payout() {
        pending.entrySet().removeIf(entry -> {
            Player player = Bukkit.getPlayer(entry.getKey());
            return player != null && deposit(player, entry.getValue());
        });
        if (--secondsToSummary > 0) {
            return;
        }
        secondsToSummary = summaryInterval();
        for (Map.Entry<UUID, double[]> entry : summary.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null && plugin.data().get(player).setting(Setting.SELL_SUMMARY)) {
                plugin.msg().send(player, "auto-sell-summary", "money", Text.compact(entry.getValue()[0]),
                        "items", Text.compact(entry.getValue()[1]));
            }
        }
        summary.clear();
    }
}
