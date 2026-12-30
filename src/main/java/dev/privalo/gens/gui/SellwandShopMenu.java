package dev.privalo.gens.gui;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.util.Inventories;
import dev.privalo.gens.util.Text;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** Sellwand shop: every tier of sellwands.yml with a price ≥ 0, bought with Vault money (big prices ask first). */
public final class SellwandShopMenu extends Menu {

    public SellwandShopMenu(RadiantGens plugin, Player viewer) {
        super(plugin, viewer);
    }

    @Override
    protected String titleKey() {
        return "sellwands";
    }

    @Override
    protected int rows() {
        return 4;
    }

    @Override
    protected void build() {
        int[] slots = innerSlots(4);
        List<String> ids = plugin.sellwands().ids();
        int index = 0;
        for (String id : ids) {
            ConfigurationSection s = plugin.sellwands().section(id);
            if (s == null || index >= slots.length || s.getDouble("price", -1) < 0) {
                continue;
            }
            double price = s.getDouble("price");
            ItemStack icon = plugin.sellwands().create(id, 0);
            ItemMeta meta = icon.getItemMeta();
            List<net.kyori.adventure.text.Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
            for (String line : items().lines("sellwands.buy-lore", "price", plugin.money(price))) {
                lore.add(Text.item(line));
            }
            meta.lore(lore);
            icon.setItemMeta(meta);
            ItemStack subject = plugin.sellwands().create(id, 0);
            set(slots[index++], icon, click -> confirm(expensive(price), subject, plugin.guiText("confirm-details.buy")
                    .replace("%amount%", "1").replace("%item%", plugin.sellwands().name(id)).replace("%cost%", plugin.money(price)),
                    () -> buy(id, price)));
        }
        if (index == 0) {
            set(13, items().button("empty"), null);
        }
        back(() -> new MainMenu(plugin, viewer).open());
    }

    private void buy(String id, double price) {
        if (!viewer.hasPermission("radiantgens.sellwand")) {
            plugin.msg().send(viewer, "no-permission");
            return;
        }
        if (price > 0) {
            if (!plugin.vault().available()) {
                plugin.msg().send(viewer, "no-economy");
                return;
            }
            if (!plugin.vault().withdraw(viewer, price)) {
                plugin.msg().send(viewer, "not-enough-money", "cost", plugin.money(price));
                return;
            }
        }
        ItemStack wand = plugin.sellwands().create(id, 0);
        if (wand != null) {
            Inventories.give(viewer, wand);
            plugin.msg().send(viewer, "sellwand-bought", "wand", plugin.sellwands().name(id),
                    "cost", plugin.money(price));
        }
    }
}
