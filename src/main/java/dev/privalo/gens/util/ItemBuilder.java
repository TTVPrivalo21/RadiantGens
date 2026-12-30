package dev.privalo.gens.util;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Fluent item creation with MiniMessage names/lore (italic removed) and PDC values. */
public final class ItemBuilder {

    private final ItemStack item;
    private final ItemMeta meta;
    private final List<String> lore = new ArrayList<>();

    private ItemBuilder(ItemStack item) {
        this.item = item;
        this.meta = item.getItemMeta();
    }

    public static ItemBuilder of(Material material) {
        return new ItemBuilder(new ItemStack(material == null || !material.isItem() || material.isAir() ? Material.STONE : material));
    }

    public static ItemBuilder of(String material, Material fallback) {
        return of(material(material, fallback));
    }

    /** Material by name ("diamond_block", "minecraft:diamond"), or the fallback. */
    public static Material material(String name, Material fallback) {
        if (name == null || name.isBlank()) {
            return fallback;
        }
        Material material = Material.matchMaterial(name.trim().toUpperCase(Locale.ROOT));
        return material == null || material.isAir() || !material.isItem() ? fallback : material;
    }

    public ItemBuilder amount(int amount) {
        item.setAmount(Math.max(1, Math.min(item.getMaxStackSize(), amount)));
        return this;
    }

    public ItemBuilder name(String miniMessage) {
        if (meta != null && miniMessage != null && !miniMessage.isEmpty()) {
            meta.displayName(Text.item(miniMessage));
        }
        return this;
    }

    public ItemBuilder lore(String... lines) {
        for (String line : lines) {
            if (line != null) {
                lore.addAll(List.of(line.split("\n", -1)));
            }
        }
        return this;
    }

    public ItemBuilder lore(List<String> lines) {
        for (String line : lines) {
            lore(line);
        }
        return this;
    }

    public ItemBuilder glow(boolean glow) {
        if (meta != null && glow) {
            meta.setEnchantmentGlintOverride(true);
        }
        return this;
    }

    public ItemBuilder modelData(int data) {
        if (meta != null && data > 0) {
            meta.setCustomModelData(data);
        }
        return this;
    }

    public ItemBuilder hideAll() {
        if (meta != null) {
            meta.addItemFlags(ItemFlag.values());
        }
        return this;
    }

    public ItemBuilder skull(OfflinePlayer owner) {
        if (meta instanceof SkullMeta skull && owner != null) {
            skull.setOwningPlayer(owner);
        }
        return this;
    }

    public <T, Z> ItemBuilder pdc(NamespacedKey key, PersistentDataType<T, Z> type, Z value) {
        if (meta != null && value != null) {
            meta.getPersistentDataContainer().set(key, type, value);
        }
        return this;
    }

    public ItemStack build() {
        if (meta != null) {
            if (!lore.isEmpty()) {
                meta.lore(Text.items(lore));
            }
            item.setItemMeta(meta);
        }
        return item;
    }
}
