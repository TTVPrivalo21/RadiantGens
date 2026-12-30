package dev.privalo.gens.gui;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.gen.GenTier;
import dev.privalo.gens.gen.Generator;
import dev.privalo.gens.util.ItemBuilder;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Quick upgrade: one icon per tier the player owns; click upgrades one, shift-click all of that tier. */
public final class UpgradeMenu extends Menu {

    private final int page;

    public UpgradeMenu(RadiantGens plugin, Player viewer, int page) {
        super(plugin, viewer);
        this.page = page;
    }

    @Override
    protected String titleKey() {
        return "upgrade";
    }

    @Override
    protected int rows() {
        return 6;
    }

    @Override
    protected void build() {
        Map<GenTier, Integer> counts = new LinkedHashMap<>();
        for (GenTier tier : plugin.registry().all()) {
            counts.put(tier, 0);
        }
        for (Generator gen : plugin.generators().owned(viewer.getUniqueId())) {
            if (gen.tier() != null && !gen.corrupted()) {
                counts.merge(gen.tier(), 1, Integer::sum);
            }
        }
        List<GenTier> owned = new ArrayList<>();
        for (Map.Entry<GenTier, Integer> entry : counts.entrySet()) {
            if (entry.getValue() > 0) {
                owned.add(entry.getKey());
            }
        }
        paged(owned, page, tier -> {
            GenTier next = plugin.registry().next(tier);
            int count = counts.get(tier);
            List<String> lore = next == null
                    ? items().lines("upgrade.max-lore", "amount", String.valueOf(count))
                    : items().lines("upgrade.lore", "amount", String.valueOf(count), "next", next.name(),
                    "cost", plugin.money(tier.upgradeCost()), "total", plugin.money(tier.upgradeCost() * count));
            return ItemBuilder.of(tier.block()).name(tier.name()).lore(lore).amount(Math.min(64, count)).hideAll().build();
        }, tier -> click -> {
            GenTier next = plugin.registry().next(tier);
            boolean all = click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT;
            int amount = all ? counts.get(tier) : 1;
            double cost = tier.upgradeCost() * amount;
            boolean ask = next != null && ((all && amount > 1 && asks("upgrade-all")) || expensive(cost));
            confirm(ask, ItemBuilder.of(tier.block()).name(tier.name()).amount(Math.max(1, Math.min(64, amount))).hideAll().build(),
                    plugin.guiText("confirm-details.upgrade-tier").replace("%amount%", String.valueOf(amount))
                            .replace("%from%", tier.name()).replace("%next%", next == null ? "-" : next.name())
                            .replace("%cost%", plugin.money(cost)),
                    () -> plugin.actions().upgradeTier(viewer, tier, all ? Integer.MAX_VALUE : 1));
        }, p -> new UpgradeMenu(plugin, viewer, p).open());
        back(() -> new MainMenu(plugin, viewer).open());
    }
}
