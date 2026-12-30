package dev.privalo.gens.gui;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.gen.GenTier;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** Generator shop: every tier (28 per page), buy 1 / 16 / 64 with Vault money. */
public final class ShopMenu extends Menu {

    private final int page;

    public ShopMenu(RadiantGens plugin, Player viewer, int page) {
        super(plugin, viewer);
        this.page = page;
    }

    @Override
    protected String titleKey() {
        return "shop";
    }

    @Override
    protected int rows() {
        return 6;
    }

    @Override
    protected void build() {
        List<GenTier> tiers = plugin.registry().all();
        paged(tiers, page, this::icon, tier -> click -> {
            if (!plugin.actions().canBuy(viewer, tier)) {
                plugin.msg().send(viewer, "tier-locked", "tier", tier.name());
                return;
            }
            int amount = click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT ? 64 : (click == ClickType.RIGHT ? 16 : 1);
            double cost = tier.price() * amount;
            confirm(expensive(cost), plugin.registry().item(tier, Math.min(64, amount)), plugin.guiText("confirm-details.buy")
                    .replace("%amount%", String.valueOf(amount)).replace("%item%", tier.name()).replace("%cost%", plugin.money(cost)),
                    () -> plugin.actions().buy(viewer, tier, amount));
        }, p -> new ShopMenu(plugin, viewer, p).open());
        back(() -> new MainMenu(plugin, viewer).open());
    }

    private ItemStack icon(GenTier tier) {
        ItemStack item = plugin.registry().item(tier, 1);
        ItemMeta meta = item.getItemMeta();
        List<net.kyori.adventure.text.Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
        boolean can = plugin.actions().canBuy(viewer, tier);
        for (String line : items().lines(can ? "shop.buy-lore" : "shop.locked-lore",
                "price", plugin.money(tier.price()), "price16", plugin.money(tier.price() * 16),
                "price64", plugin.money(tier.price() * 64))) {
            lore.add(dev.privalo.gens.util.Text.item(line));
        }
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }
}
