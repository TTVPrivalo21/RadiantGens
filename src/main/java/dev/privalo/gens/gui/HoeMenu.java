package dev.privalo.gens.gui;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.hoe.HoeData;
import dev.privalo.gens.hoe.HoeEnchant;
import dev.privalo.gens.hoe.HoeManager;
import dev.privalo.gens.util.ItemBuilder;
import dev.privalo.gens.util.Text;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Hoe upgrade menu (/hoe or shift + right-click with the hoe): stats and XP bar, one icon per enchant
 * (left +1, right +5, shift = max affordable), prestige and the token shop.
 */
public final class HoeMenu extends Menu {

    private static final int[] ENCHANT_SLOTS = {28, 29, 30, 31, 32, 33, 34};

    public HoeMenu(RadiantGens plugin, Player viewer) {
        super(plugin, viewer);
    }

    @Override
    protected String titleKey() {
        return "hoe";
    }

    @Override
    protected int rows() {
        return 6;
    }

    @Override
    protected void build() {
        ItemStack held = viewer.getInventory().getItemInMainHand();
        HoeData data = plugin.hoes().read(held);
        if (data == null) {
            set(22, items().button("hoe-missing"), null);
            back(() -> new MainMenu(plugin, viewer).open());
            return;
        }
        long tokens = plugin.data().get(viewer).tokens();
        List<String> stats = new ArrayList<>();
        for (String line : items().lines("hoe.stats-lore", "tokens_balance", Text.compact(tokens))) {
            stats.add(plugin.hoes().placeholders(line, data));
        }
        set(13, ItemBuilder.of(held.getType()).name(plugin.hoes().placeholders(plugin.guiText("hoe.stats-name"), data))
                .lore(stats).glow(true).hideAll().build(), null);
        set(22, ItemBuilder.of(Material.EXPERIENCE_BOTTLE)
                .name(plugin.hoes().placeholders(plugin.guiText("hoe.xp-name"), data))
                .lore(plugin.hoes().placeholders(plugin.guiText("hoe.xp-bar"), data))
                .build(), null);
        HoeEnchant[] enchants = HoeEnchant.values();
        for (int i = 0; i < enchants.length && i < ENCHANT_SLOTS.length; i++) {
            HoeEnchant enchant = enchants[i];
            set(ENCHANT_SLOTS[i], icon(enchant, data, tokens), click -> {
                int amount = click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT ? HoeManager.MAX
                        : (click == ClickType.RIGHT ? 5 : 1);
                plugin.hoes().upgrade(viewer, enchant, amount);
                open();
            });
        }
        boolean canPrestige = data.level() >= plugin.hoes().maxLevel() && data.prestige() < plugin.hoes().maxPrestige();
        set(47, items().button(canPrestige ? "prestige" : "prestige-locked", "prestige", String.valueOf(data.prestige()),
                "max_prestige", String.valueOf(plugin.hoes().maxPrestige()), "level", String.valueOf(plugin.hoes().maxLevel()),
                "cost", Text.compact(plugin.hoesFile().get().getLong("prestige.cost-tokens", 0))), click -> confirm(
                canPrestige && asks("prestige"), items().button("prestige", "prestige", String.valueOf(data.prestige() + 1),
                        "max_prestige", String.valueOf(plugin.hoes().maxPrestige()),
                        "cost", Text.compact(plugin.hoesFile().get().getLong("prestige.cost-tokens", 0))),
                plugin.guiText("confirm-details.prestige").replace("%prestige%", String.valueOf(data.prestige() + 1)),
                () -> plugin.hoes().prestige(viewer)));
        set(51, items().button("token-shop", "tokens", Text.compact(tokens)), click -> new TokenShopMenu(plugin, viewer, 0).open());
        back(() -> new MainMenu(plugin, viewer).open());
    }

    private ItemStack icon(HoeEnchant enchant, HoeData data, long tokens) {
        ConfigurationSection s = plugin.hoes().enchant(enchant);
        int level = data.enchant(enchant);
        int max = plugin.hoes().maxLevel(enchant);
        List<String> lore = new ArrayList<>(s.getStringList("description"));
        if (!plugin.hoes().enabled(enchant)) {
            lore.addAll(items().lines("hoe.disabled-lore"));
        } else if (level >= max) {
            lore.addAll(items().lines("hoe.enchant-max-lore", "level", String.valueOf(level), "max", String.valueOf(max)));
        } else {
            int five = Math.min(5, max - level);
            int affordable = plugin.hoes().affordable(enchant, level, tokens, Integer.MAX_VALUE);
            lore.addAll(items().lines("hoe.enchant-lore", "level", String.valueOf(level), "max", String.valueOf(max),
                    "cost1", Text.compact(plugin.hoes().cost(enchant, level)),
                    "cost5", Text.compact(plugin.hoes().cost(enchant, level, five)), "five", String.valueOf(five),
                    "affordable", String.valueOf(affordable),
                    "costmax", Text.compact(plugin.hoes().cost(enchant, level, affordable)),
                    "required", String.valueOf(s.getInt("required-level", 1))));
        }
        return ItemBuilder.of(s.getString("icon", "ENCHANTED_BOOK"), Material.ENCHANTED_BOOK)
                .name(plugin.hoes().name(enchant) + " <gray>" + level + "/" + max)
                .lore(lore)
                .amount(Math.max(1, Math.min(64, level)))
                .glow(level > 0)
                .hideAll()
                .build();
    }
}
