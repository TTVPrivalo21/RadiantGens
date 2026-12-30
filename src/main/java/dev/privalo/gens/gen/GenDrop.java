package dev.privalo.gens.gen;

import dev.privalo.gens.util.ItemBuilder;
import dev.privalo.gens.util.Keys;
import dev.privalo.gens.util.Text;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * One weighted drop entry of a generator tier: an item (normal, enhanced/rare or custom), a list of console
 * commands, or both. The item carries "tierId:dropId" in its PDC so its sell value is always found.
 */
public final class GenDrop {

    private final String tier;
    private final String id;
    private final double weight;
    private final Material material;
    private final int minAmount;
    private final int maxAmount;
    private final double value;
    private final List<String> commands;
    private final String message;
    private final boolean runOffline;
    private final ItemStack template;

    private GenDrop(String tier, String id, double weight, Material material, int minAmount, int maxAmount, double value,
                    List<String> commands, String message, boolean runOffline, ItemStack template) {
        this.tier = tier;
        this.id = id;
        this.weight = weight;
        this.material = material;
        this.minAmount = minAmount;
        this.maxAmount = maxAmount;
        this.value = value;
        this.commands = commands;
        this.message = message;
        this.runOffline = runOffline;
        this.template = template;
    }

    /** Parses drops.&lt;id&gt;; returns null (with a reason in {@code problems}) when unusable. */
    static GenDrop parse(String tier, String id, ConfigurationSection s, Keys keys, String loreTemplate, List<String> problems) {
        double weight = s.getDouble("weight", 1);
        if (weight <= 0) {
            problems.add("tiers." + tier + ".drops." + id + ": weight debe ser > 0");
            return null;
        }
        List<String> commands = new ArrayList<>(s.getStringList("commands"));
        String materialName = s.getString("material", "");
        Material material = materialName.isBlank() ? null : ItemBuilder.material(materialName, null);
        if (!materialName.isBlank() && material == null) {
            problems.add("tiers." + tier + ".drops." + id + ": material inválido '" + materialName + "'");
            return null;
        }
        if (material == null && commands.isEmpty()) {
            problems.add("tiers." + tier + ".drops." + id + ": necesita material, commands o ambos");
            return null;
        }
        int[] amount = range(s.getString("amount", "1"));
        double value = Math.max(0, s.getDouble("value", 0));
        ItemStack template = null;
        if (material != null) {
            String name = s.getString("name", "");
            List<String> lore = new ArrayList<>(s.getStringList("lore"));
            if (!loreTemplate.isEmpty()) {
                lore.add(loreTemplate.replace("%value%", Text.compact(value)));
            }
            template = ItemBuilder.of(material)
                    .name(name)
                    .lore(lore)
                    .glow(s.getBoolean("glow", false))
                    .modelData(s.getInt("custom-model-data", 0))
                    .pdc(keys.drop, PersistentDataType.STRING, tier + ":" + id)
                    .build();
        }
        return new GenDrop(tier, id, weight, material, amount[0], amount[1], value, commands,
                s.getString("message", ""), s.getBoolean("run-offline", false), template);
    }

    /** "3" → [3,3], "1-4" → [1,4] (at least 1). */
    static int[] range(String text) {
        try {
            String[] parts = text.trim().split("-", 2);
            int min = Math.max(1, Integer.parseInt(parts[0].trim()));
            int max = parts.length > 1 ? Math.max(min, Integer.parseInt(parts[1].trim())) : min;
            return new int[]{min, max};
        } catch (NumberFormatException ex) {
            return new int[]{1, 1};
        }
    }

    public String tier() {
        return tier;
    }

    public String id() {
        return id;
    }

    /** "tierId:dropId" key also stored in the item PDC and in virtual buffers. */
    public String key() {
        return tier + ":" + id;
    }

    public double weight() {
        return weight;
    }

    public boolean hasItem() {
        return template != null;
    }

    public Material material() {
        return material;
    }

    public int rollAmount() {
        return minAmount >= maxAmount ? minAmount : ThreadLocalRandom.current().nextInt(minAmount, maxAmount + 1);
    }

    public double averageAmount() {
        return (minAmount + maxAmount) / 2.0;
    }

    public String amountText() {
        return minAmount == maxAmount ? String.valueOf(minAmount) : minAmount + "-" + maxAmount;
    }

    /** Sell value of ONE item of this drop. */
    public double value() {
        return value;
    }

    public List<String> commands() {
        return commands;
    }

    public String message() {
        return message;
    }

    public boolean runOffline() {
        return runOffline;
    }

    /** A fresh copy of the drop item (amount 1). */
    public ItemStack item() {
        return template == null ? null : template.clone();
    }
}
