package dev.privalo.gens.util;

import org.bukkit.NamespacedKey;
import org.bukkit.plugin.Plugin;

/** Every PersistentDataContainer key used by RadiantGens (namespace "radiantgens"). */
public final class Keys {

    /** Generator item: tier id. */
    public final NamespacedKey genTier;
    /** Generator item: internal level kept when a generator is picked up. */
    public final NamespacedKey genLevel;
    /** Generator drop item: "tierId:dropId" (used to look up its sell value). */
    public final NamespacedKey drop;
    /** Item entity spawned by a generator: UUID of the generator's owner (nearby sellwand selling respects it). */
    public final NamespacedKey dropOwner;
    /** Chunk index of the generators placed in it ("x,y,z|tier|owner;..."). */
    public final NamespacedKey chunkIndex;
    /** Sellwand: tier id, remaining uses (-1 = infinite) and multiplier. */
    public final NamespacedKey wandTier;
    public final NamespacedKey wandUses;
    public final NamespacedKey wandMultiplier;
    /** Harvester hoe data. */
    public final NamespacedKey hoe;
    public final NamespacedKey hoeOwner;
    public final NamespacedKey hoeOwnerName;
    public final NamespacedKey hoeLevel;
    public final NamespacedKey hoeXp;
    public final NamespacedKey hoeHarvested;
    public final NamespacedKey hoeTokens;
    public final NamespacedKey hoePrestige;
    /** Chunk: packed positions of the self-dropping crops placed by players. */
    public final NamespacedKey placedCrops;
    /** GUI icons: marks a stack as a menu button so it can never leave a menu. */
    public final NamespacedKey guiIcon;
    private final Plugin plugin;

    public Keys(Plugin plugin) {
        this.plugin = plugin;
        genTier = key("gen_tier");
        genLevel = key("gen_level");
        drop = key("drop");
        dropOwner = key("drop_owner");
        chunkIndex = key("chunk_gens");
        wandTier = key("wand_tier");
        wandUses = key("wand_uses");
        wandMultiplier = key("wand_multiplier");
        hoe = key("hoe");
        hoeOwner = key("hoe_owner");
        hoeOwnerName = key("hoe_owner_name");
        hoeLevel = key("hoe_level");
        hoeXp = key("hoe_xp");
        hoeHarvested = key("hoe_harvested");
        hoeTokens = key("hoe_tokens");
        hoePrestige = key("hoe_prestige");
        placedCrops = key("placed_crops");
        guiIcon = key("gui_icon");
    }

    /** Key of one hoe enchant level ("ench_area_harvester"). */
    public NamespacedKey enchant(String id) {
        return key("ench_" + id);
    }

    private NamespacedKey key(String name) {
        return new NamespacedKey(plugin, name);
    }
}
