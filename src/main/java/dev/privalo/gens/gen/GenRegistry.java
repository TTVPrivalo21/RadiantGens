package dev.privalo.gens.gen;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.util.ItemBuilder;
import dev.privalo.gens.util.Messages;
import dev.privalo.gens.util.Text;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every generator tier: gens.yml → tiers plus any extra file in plugins/RadiantGens/generators/*.yml
 * (same format, one or many tiers per file) so tiers can be split or shared modularly.
 */
public final class GenRegistry {

    private final RadiantGens plugin;
    private final Map<String, GenTier> byId = new LinkedHashMap<>();
    private List<GenTier> ordered = new ArrayList<>();

    public GenRegistry(RadiantGens plugin) {
        this.plugin = plugin;
    }

    public void load() {
        byId.clear();
        List<String> problems = new ArrayList<>();
        YamlConfiguration main = plugin.gensFile().get();
        String dropLore = main.getString("drop-item.value-line", "");
        readTiers(main.getConfigurationSection("tiers"), "gens.yml", dropLore, problems);

        File folder = new File(plugin.getDataFolder(), "generators");
        if (!folder.isDirectory() && !folder.mkdirs()) {
            plugin.getLogger().warning("No se pudo crear la carpeta generators/.");
        }
        File[] extra = folder.listFiles((dir, name) -> name.endsWith(".yml"));
        if (extra != null) {
            Arrays.sort(extra);
            for (File file : extra) {
                YamlConfiguration yaml = new YamlConfiguration();
                try {
                    yaml.load(file);
                } catch (IOException | InvalidConfigurationException ex) {
                    problems.add("generators/" + file.getName() + ": YAML inválido (" + ex.getMessage() + ")");
                    continue;
                }
                ConfigurationSection tiers = yaml.getConfigurationSection("tiers");
                readTiers(tiers == null ? yaml : tiers, "generators/" + file.getName(), dropLore, problems);
            }
        }
        ordered = new ArrayList<>(byId.values());
        ordered.sort(Comparator.comparingInt(GenTier::number));
        for (String problem : problems) {
            plugin.getLogger().warning("[gens] " + problem);
        }
        plugin.getLogger().info(ordered.size() + " tiers de generador cargados.");
    }

    private void readTiers(ConfigurationSection root, String source, String dropLore, List<String> problems) {
        if (root == null) {
            return;
        }
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null || !s.isConfigurationSection("drops")) {
                continue;
            }
            String key = id.toLowerCase(Locale.ROOT);
            if (byId.containsKey(key)) {
                problems.add(source + ": el tier '" + key + "' ya existe; se ignora el duplicado");
                continue;
            }
            Material block = ItemBuilder.material(s.getString("block", ""), null);
            if (block == null || !block.isBlock()) {
                problems.add(source + " tiers." + id + ": block '" + s.getString("block") + "' no es un bloque válido");
                continue;
            }
            List<GenDrop> drops = new ArrayList<>();
            double total = 0;
            ConfigurationSection dropSection = s.getConfigurationSection("drops");
            for (String dropId : dropSection.getKeys(false)) {
                ConfigurationSection d = dropSection.getConfigurationSection(dropId);
                if (d == null) {
                    continue;
                }
                GenDrop drop = GenDrop.parse(key, dropId.toLowerCase(Locale.ROOT), d, plugin.keys(), dropLore, problems);
                if (drop != null) {
                    drops.add(drop);
                    total += drop.weight();
                }
            }
            if (drops.isEmpty()) {
                problems.add(source + " tiers." + id + ": sin drops válidos; tier ignorado");
                continue;
            }
            long interval = Math.max(250, (long) (s.getDouble("interval", 10) * 1000));
            byId.put(key, new GenTier(key, s.getInt("tier", byId.size() + 1), s.getString("name", Text.pretty(block.name())),
                    block, interval, Math.max(0, s.getDouble("price", 0)), Math.max(0, s.getDouble("upgrade-cost", 0)),
                    s.getDouble("repair-cost", -1), s.getString("permission", ""), s.getBoolean("buyable", true),
                    List.copyOf(drops), total, List.copyOf(s.getStringList("description"))));
        }
    }

    public List<GenTier> all() {
        return ordered;
    }

    public int size() {
        return ordered.size();
    }

    public GenTier get(String id) {
        return id == null ? null : byId.get(id.toLowerCase(Locale.ROOT));
    }

    /** By id ("diamond") or by tier number ("16"). */
    public GenTier find(String text) {
        GenTier tier = get(text);
        if (tier != null || text == null) {
            return tier;
        }
        try {
            int number = Integer.parseInt(text.trim());
            for (GenTier t : ordered) {
                if (t.number() == number) {
                    return t;
                }
            }
        } catch (NumberFormatException ex) {
            return null;
        }
        return null;
    }

    /** The tier {@code steps} positions above (clamped to the highest), or the same tier at the top. */
    public GenTier above(GenTier tier, int steps) {
        int index = ordered.indexOf(tier);
        if (index < 0) {
            return tier;
        }
        return ordered.get(Math.min(ordered.size() - 1, index + Math.max(0, steps)));
    }

    /** Next tier, or null at the top. */
    public GenTier next(GenTier tier) {
        int index = ordered.indexOf(tier);
        return index < 0 || index + 1 >= ordered.size() ? null : ordered.get(index + 1);
    }

    /** Position (1-based) in the progression. */
    public int position(GenTier tier) {
        return ordered.indexOf(tier) + 1;
    }

    public GenTier random() {
        return ordered.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(ordered.size()));
    }

    public List<String> ids() {
        return new ArrayList<>(byId.keySet());
    }

    // ── items ──

    /** Generator item of a tier (amount clamped to the max stack). */
    public ItemStack item(GenTier tier, int amount) {
        return item(tier, amount, 0);
    }

    /** Generator item that remembers its internal level (shown in the lore, restored when placed). */
    public ItemStack item(GenTier tier, int amount, int level) {
        YamlConfiguration yaml = plugin.gensFile().get();
        String name = Messages.apply(yaml.getString("generator-item.name", "%name%"), "name", tier.name(),
                "tier", String.valueOf(tier.number()));
        List<String> lore = new ArrayList<>();
        for (String line : yaml.getStringList("generator-item.lore")) {
            if (line.contains("%description%")) {
                lore.addAll(tier.description());
                continue;
            }
            if (line.contains("%drops%")) {
                for (GenDrop drop : tier.drops()) {
                    lore.add(Messages.apply(yaml.getString("generator-item.drop-line", "%drop%"),
                            "drop", dropName(drop), "chance", Text.number(tier.chance(drop)),
                            "amount", drop.amountText(), "value", Text.compact(drop.value())));
                }
                continue;
            }
            if (line.contains("%level%") && level <= 0) {
                continue;
            }
            lore.add(Messages.apply(line, "level", String.valueOf(level), "tier", String.valueOf(tier.number()), "name", tier.name(),
                    "interval", Text.number(tier.intervalMs() / 1000.0), "price", Text.compact(tier.price()),
                    "upgrade", tier.upgradeCost() > 0 && next(tier) != null ? Text.compact(tier.upgradeCost()) : "-"));
        }
        ItemBuilder builder = ItemBuilder.of(tier.block())
                .name(name)
                .lore(lore)
                .glow(yaml.getBoolean("generator-item.glow", true))
                .pdc(plugin.keys().genTier, PersistentDataType.STRING, tier.id())
                .amount(amount);
        if (level > 0) {
            builder.pdc(plugin.keys().genLevel, PersistentDataType.INTEGER, level);
        }
        return builder.build();
    }

    /** Display name of a drop for menus and lore. */
    public String dropName(GenDrop drop) {
        if (!drop.hasItem()) {
            return plugin.gensFile().get().getString("drop-item.command-name", "<#FFB020>Recompensa");
        }
        ItemMeta meta = drop.item().getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            return net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().serialize(meta.displayName());
        }
        return "<white>" + Text.pretty(drop.material().name());
    }

    /** Tier of a generator item, or null when the stack is not one. */
    public GenTier tierOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return null;
        }
        String id = item.getItemMeta().getPersistentDataContainer().get(plugin.keys().genTier, PersistentDataType.STRING);
        return get(id);
    }

    /** Internal level stored in a generator item (0 when none). */
    public int levelOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return 0;
        }
        return item.getItemMeta().getPersistentDataContainer().getOrDefault(plugin.keys().genLevel, PersistentDataType.INTEGER, 0);
    }

    /** Drop entry an item came from ("tier:drop" in its PDC), or null. */
    public GenDrop dropOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return null;
        }
        String key = item.getItemMeta().getPersistentDataContainer().get(plugin.keys().drop, PersistentDataType.STRING);
        return dropByKey(key);
    }

    public GenDrop dropByKey(String key) {
        if (key == null) {
            return null;
        }
        int colon = key.indexOf(':');
        if (colon <= 0) {
            return null;
        }
        GenTier tier = get(key.substring(0, colon));
        return tier == null ? null : tier.drop(key.substring(colon + 1));
    }
}
