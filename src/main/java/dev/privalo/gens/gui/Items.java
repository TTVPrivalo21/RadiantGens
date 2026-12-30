package dev.privalo.gens.gui;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.util.ItemBuilder;
import dev.privalo.gens.util.Messages;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Menu icons from gui.yml → buttons.&lt;key&gt; with %placeholder% replacement. */
public final class Items {

    private final RadiantGens plugin;

    public Items(RadiantGens plugin) {
        this.plugin = plugin;
    }

    public ItemStack filler() {
        return pane(plugin.guiFile().get().getString("filler", "BLACK_STAINED_GLASS_PANE"));
    }

    public ItemStack innerFiller() {
        return pane(plugin.guiFile().get().getString("inner-filler", "GRAY_STAINED_GLASS_PANE"));
    }

    private static ItemStack pane(String material) {
        return ItemBuilder.of(material, Material.BLACK_STAINED_GLASS_PANE).name("<gray> ").hideAll().build();
    }

    /** Button with the configured material/name/lore; {@code extraLore} lines are appended. */
    public ItemStack button(String key, List<String> extraLore, String... kv) {
        ConfigurationSection s = plugin.guiFile().get().getConfigurationSection("buttons." + key);
        Material fallback = Material.PAPER;
        if (s == null) {
            return ItemBuilder.of(fallback).name("<red>" + key).build();
        }
        List<String> lore = new ArrayList<>();
        for (String line : s.getStringList("lore")) {
            lore.add(Messages.apply(line, kv));
        }
        lore.addAll(extraLore);
        return ItemBuilder.of(s.getString("material", "PAPER"), fallback)
                .name(Messages.apply(s.getString("name", key), kv))
                .lore(lore)
                .glow(s.getBoolean("glow", false))
                .hideAll()
                .build();
    }

    public ItemStack button(String key, String... kv) {
        return button(key, List.of(), kv);
    }

    /** Raw string list from gui.yml with placeholders. */
    public List<String> lines(String path, String... kv) {
        List<String> out = new ArrayList<>();
        for (String line : plugin.guiFile().get().getStringList(path)) {
            out.add(Messages.apply(line, kv));
        }
        return out;
    }
}
