package dev.privalo.gens.hoe;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.data.PlayerData;
import dev.privalo.gens.data.Setting;
import dev.privalo.gens.util.Fx;
import dev.privalo.gens.util.ItemBuilder;
import dev.privalo.gens.util.Messages;
import dev.privalo.gens.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Harvester hoes: creation, PDC read/write (owner, level, XP, harvested crops, tokens, prestige, enchant levels),
 * level-ups, enchant upgrades paid with tokens, prestige and the held-item potion effects (haste / speed).
 */
public final class HoeManager {

    /** Upgrade amounts offered by the menu. */
    public static final int MAX = Integer.MAX_VALUE;

    private final RadiantGens plugin;
    private BukkitTask effects;

    public HoeManager(RadiantGens plugin) {
        this.plugin = plugin;
    }

    private YamlConfiguration cfg() {
        return plugin.hoesFile().get();
    }

    public void start() {
        if (effects != null) {
            effects.cancel();
        }
        effects = Bukkit.getScheduler().runTaskTimer(plugin, this::applyEffects, 40L, 40L);
    }

    public void stop() {
        if (effects != null) {
            effects.cancel();
            effects = null;
        }
    }

    // ── item ↔ data ──

    public boolean isHoe(ItemStack item) {
        return item != null && item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(plugin.keys().hoe);
    }

    public ItemStack create(Player owner, int level) {
        HoeData data = new HoeData(owner.getUniqueId(), owner.getName());
        data.level = Math.max(1, Math.min(maxLevel(), level));
        ItemStack item = ItemBuilder.of(cfg().getString("item.material", "NETHERITE_HOE"), Material.NETHERITE_HOE)
                .pdc(plugin.keys().hoe, PersistentDataType.BYTE, (byte) 1)
                .build();
        write(item, data);
        return item;
    }

    public HoeData read(ItemStack item) {
        if (!isHoe(item)) {
            return null;
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        UUID owner;
        try {
            owner = UUID.fromString(pdc.getOrDefault(plugin.keys().hoeOwner, PersistentDataType.STRING, ""));
        } catch (IllegalArgumentException ex) {
            owner = null;
        }
        HoeData data = new HoeData(owner, pdc.getOrDefault(plugin.keys().hoeOwnerName, PersistentDataType.STRING, "?"));
        data.level = Math.max(1, pdc.getOrDefault(plugin.keys().hoeLevel, PersistentDataType.INTEGER, 1));
        data.xp = pdc.getOrDefault(plugin.keys().hoeXp, PersistentDataType.DOUBLE, 0.0);
        data.harvested = pdc.getOrDefault(plugin.keys().hoeHarvested, PersistentDataType.LONG, 0L);
        data.tokens = pdc.getOrDefault(plugin.keys().hoeTokens, PersistentDataType.LONG, 0L);
        data.prestige = pdc.getOrDefault(plugin.keys().hoePrestige, PersistentDataType.INTEGER, 0);
        for (HoeEnchant enchant : HoeEnchant.values()) {
            int level = pdc.getOrDefault(plugin.keys().enchant(enchant.id()), PersistentDataType.INTEGER, 0);
            data.setEnchant(enchant, Math.min(level, maxLevel(enchant)));
        }
        return data;
    }

    /** Stores the data in the item and rebuilds its name and lore. */
    public void write(ItemStack item, HoeData data) {
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(plugin.keys().hoe, PersistentDataType.BYTE, (byte) 1);
        if (data.owner != null) {
            pdc.set(plugin.keys().hoeOwner, PersistentDataType.STRING, data.owner.toString());
        }
        pdc.set(plugin.keys().hoeOwnerName, PersistentDataType.STRING, data.ownerName == null ? "?" : data.ownerName);
        pdc.set(plugin.keys().hoeLevel, PersistentDataType.INTEGER, data.level);
        pdc.set(plugin.keys().hoeXp, PersistentDataType.DOUBLE, data.xp);
        pdc.set(plugin.keys().hoeHarvested, PersistentDataType.LONG, data.harvested);
        pdc.set(plugin.keys().hoeTokens, PersistentDataType.LONG, data.tokens);
        pdc.set(plugin.keys().hoePrestige, PersistentDataType.INTEGER, data.prestige);
        for (HoeEnchant enchant : HoeEnchant.values()) {
            int level = data.enchant(enchant);
            if (level > 0) {
                pdc.set(plugin.keys().enchant(enchant.id()), PersistentDataType.INTEGER, level);
            } else {
                pdc.remove(plugin.keys().enchant(enchant.id()));
            }
        }
        meta.displayName(Text.item(placeholders(cfg().getString("item.name", "Harvester Hoe"), data)));
        List<String> lore = new ArrayList<>();
        for (String line : cfg().getStringList("item.lore")) {
            if (line.contains("%enchants%")) {
                boolean any = false;
                for (HoeEnchant enchant : HoeEnchant.values()) {
                    int level = data.enchant(enchant);
                    if (level > 0 && enabled(enchant)) {
                        any = true;
                        lore.add(Messages.apply(cfg().getString("item.enchant-line", "%name% %level%"),
                                "name", name(enchant), "level", String.valueOf(level), "max", String.valueOf(maxLevel(enchant))));
                    }
                }
                if (!any) {
                    lore.add(cfg().getString("item.no-enchants", "<dark_gray>-"));
                }
                continue;
            }
            lore.add(placeholders(line, data));
        }
        meta.lore(Text.items(lore));
        meta.setUnbreakable(cfg().getBoolean("item.unbreakable", true));
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        meta.setEnchantmentGlintOverride(cfg().getBoolean("item.glow", true));
        if (cfg().getInt("item.custom-model-data", 0) > 0) {
            meta.setCustomModelData(cfg().getInt("item.custom-model-data"));
        }
        item.setItemMeta(meta);
    }

    public String placeholders(String text, HoeData data) {
        double needed = xpNeeded(data.level);
        boolean max = data.level >= maxLevel();
        return Messages.apply(text, "owner", Text.escape(data.ownerName), "level", String.valueOf(data.level),
                "max_level", String.valueOf(maxLevel()), "xp", Text.compact(data.xp),
                "xp_needed", max ? "MAX" : Text.compact(needed),
                "bar", Text.bar(max ? 1 : data.xp / needed, 20, "<#2ECC71>", "<#3A3A3A>"),
                "percent", max ? "100" : Text.number(Math.min(100, data.xp * 100 / needed)),
                "harvested", Text.compact(data.harvested), "tokens", Text.compact(data.tokens),
                "prestige", String.valueOf(data.prestige), "max_prestige", String.valueOf(maxPrestige()));
    }

    // ── leveling ──

    public int maxLevel() {
        return Math.max(1, cfg().getInt("leveling.max-level", 100));
    }

    public double xpNeeded(int level) {
        return cfg().getDouble("leveling.xp-base", 50) * Math.pow(cfg().getDouble("leveling.xp-growth", 1.12), Math.max(0, level - 1));
    }

    /** Adds XP and handles level-ups; returns the number of levels gained. */
    public int addXp(HoeData data, double amount) {
        if (data.level >= maxLevel()) {
            data.xp = 0;
            return 0;
        }
        data.xp += amount;
        int gained = 0;
        while (data.level < maxLevel() && data.xp >= xpNeeded(data.level)) {
            data.xp -= xpNeeded(data.level);
            data.level++;
            gained++;
        }
        if (data.level >= maxLevel()) {
            data.xp = 0;
        }
        return gained;
    }

    public int maxPrestige() {
        return Math.max(0, cfg().getInt("prestige.max", 10));
    }

    public double tokenBonus(HoeData data) {
        return 1 + data.prestige * cfg().getDouble("prestige.token-bonus-per-prestige", 0.10);
    }

    public double xpBonus(HoeData data) {
        return 1 + data.prestige * cfg().getDouble("prestige.xp-bonus-per-prestige", 0.05);
    }

    // ── enchants ──

    public ConfigurationSection enchant(HoeEnchant enchant) {
        ConfigurationSection section = cfg().getConfigurationSection("enchants." + enchant.id());
        return section == null ? cfg().createSection("enchants." + enchant.id()) : section;
    }

    public boolean enabled(HoeEnchant enchant) {
        return enchant(enchant).getBoolean("enabled", true);
    }

    public String name(HoeEnchant enchant) {
        return enchant(enchant).getString("name", Text.pretty(enchant.name()));
    }

    public int maxLevel(HoeEnchant enchant) {
        return Math.max(1, enchant(enchant).getInt("max-level", 10));
    }

    /** Token cost to go from {@code current} to current+1. */
    public long cost(HoeEnchant enchant, int current) {
        ConfigurationSection s = enchant(enchant);
        return Math.round(s.getDouble("cost", 25) * Math.pow(s.getDouble("cost-growth", 1.1), current));
    }

    /** Total cost of {@code levels} upgrades starting at {@code current}. */
    public long cost(HoeEnchant enchant, int current, int levels) {
        long sum = 0;
        for (int i = 0; i < levels; i++) {
            sum += cost(enchant, current + i);
        }
        return sum;
    }

    /** Levels the player can buy now (bounded by {@code wanted}, the max level and their tokens). */
    public int affordable(HoeEnchant enchant, int current, long tokens, int wanted) {
        int levels = 0;
        long sum = 0;
        int max = maxLevel(enchant);
        while (levels < wanted && current + levels < max) {
            long next = cost(enchant, current + levels);
            if (sum + next > tokens) {
                break;
            }
            sum += next;
            levels++;
        }
        return levels;
    }

    /** Upgrades an enchant of the hoe in the player's main hand. */
    public void upgrade(Player player, HoeEnchant enchant, int wanted) {
        ItemStack item = player.getInventory().getItemInMainHand();
        HoeData data = read(item);
        if (data == null) {
            plugin.msg().send(player, "hoe-not-holding");
            return;
        }
        if (!enabled(enchant)) {
            plugin.msg().send(player, "hoe-enchant-disabled");
            return;
        }
        int required = enchant(enchant).getInt("required-level", 1);
        if (data.level < required && data.prestige == 0) {
            plugin.msg().send(player, "hoe-enchant-level", "level", String.valueOf(required));
            return;
        }
        int current = data.enchant(enchant);
        if (current >= maxLevel(enchant)) {
            plugin.msg().send(player, "hoe-enchant-max", "enchant", name(enchant));
            return;
        }
        PlayerData pd = plugin.data().get(player);
        int levels = affordable(enchant, current, pd.tokens(), wanted);
        if (levels <= 0) {
            plugin.msg().send(player, "not-enough-tokens", "cost", Text.compact(cost(enchant, current)));
            return;
        }
        long cost = cost(enchant, current, levels);
        if (!pd.takeTokens(cost)) {
            plugin.msg().send(player, "not-enough-tokens", "cost", Text.compact(cost));
            return;
        }
        data.setEnchant(enchant, current + levels);
        write(item, data);
        plugin.msg().send(player, "hoe-enchant-upgraded", "enchant", name(enchant), "level", String.valueOf(current + levels),
                "cost", Text.compact(cost));
        if (pd.setting(Setting.SOUNDS)) {
            Fx.sound(player, plugin.getConfig().getString("sounds.upgrade", ""));
        }
    }

    /** Prestiges the held hoe: needs max level; resets level/XP (and enchants if configured). */
    public void prestige(Player player) {
        ItemStack item = player.getInventory().getItemInMainHand();
        HoeData data = read(item);
        if (data == null) {
            plugin.msg().send(player, "hoe-not-holding");
            return;
        }
        if (data.prestige >= maxPrestige()) {
            plugin.msg().send(player, "hoe-prestige-max");
            return;
        }
        if (data.level < maxLevel()) {
            plugin.msg().send(player, "hoe-prestige-level", "level", String.valueOf(maxLevel()));
            return;
        }
        long cost = Math.max(0, cfg().getLong("prestige.cost-tokens", 0));
        PlayerData pd = plugin.data().get(player);
        if (cost > 0 && !pd.takeTokens(cost)) {
            plugin.msg().send(player, "not-enough-tokens", "cost", Text.compact(cost));
            return;
        }
        data.prestige++;
        pd.raisePrestige(data.prestige);
        data.level = 1;
        data.xp = 0;
        if (cfg().getBoolean("prestige.reset-enchants", false)) {
            data.enchants.clear();
        }
        write(item, data);
        for (String command : cfg().getStringList("prestige.commands")) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.replace("%player%", player.getName())
                    .replace("%prestige%", String.valueOf(data.prestige)));
        }
        plugin.msg().broadcast("hoe-prestiged", "player", player.getName(), "prestige", String.valueOf(data.prestige));
        if (pd.setting(Setting.SOUNDS)) {
            Fx.sound(player, plugin.getConfig().getString("sounds.prestige", ""));
        }
    }

    /** Owner check (hoes.yml → owner-only). */
    public boolean canUse(Player player, HoeData data) {
        return !cfg().getBoolean("owner-only", true) || data.owner == null || data.owner.equals(player.getUniqueId())
                || player.hasPermission("radiantgens.admin");
    }

    private void applyEffects() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            HoeData data = read(player.getInventory().getItemInMainHand());
            if (data == null || !canUse(player, data)) {
                continue;
            }
            int haste = data.enchant(HoeEnchant.HASTE);
            if (haste > 0 && enabled(HoeEnchant.HASTE)) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 60, haste - 1, true, false, true));
            }
            int speed = data.enchant(HoeEnchant.SPEED);
            if (speed > 0 && enabled(HoeEnchant.SPEED)) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, speed - 1, true, false, true));
            }
        }
    }
}
