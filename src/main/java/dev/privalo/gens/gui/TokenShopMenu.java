package dev.privalo.gens.gui;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.util.ItemBuilder;
import dev.privalo.gens.util.Text;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** Token shop (hoes.yml → token-shop.items): slots, multipliers, sellwands, generators, commands... */
public final class TokenShopMenu extends Menu {

    private final int page;

    public TokenShopMenu(RadiantGens plugin, Player viewer, int page) {
        super(plugin, viewer);
        this.page = page;
    }

    @Override
    protected String titleKey() {
        return "token-shop";
    }

    @Override
    protected String[] titlePlaceholders() {
        return new String[]{"tokens", Text.compact(plugin.data().get(viewer).tokens())};
    }

    @Override
    protected int rows() {
        return 6;
    }

    @Override
    protected void build() {
        long tokens = plugin.data().get(viewer).tokens();
        set(4, items().button("tokens-balance", "tokens", Text.compact(tokens)), null);
        paged(plugin.tokenShop().ids(), page, id -> {
            ConfigurationSection s = plugin.tokenShop().entry(id);
            long cost = s.getLong("cost", 0);
            List<String> lore = new ArrayList<>(s.getStringList("lore"));
            lore.addAll(items().lines(tokens >= cost ? "token-shop.buy-lore" : "token-shop.poor-lore", "cost", Text.compact(cost)));
            return ItemBuilder.of(s.getString("icon", "SUNFLOWER"), Material.SUNFLOWER)
                    .name(s.getString("name", id)).lore(lore).glow(s.getBoolean("glow", false)).hideAll().build();
        }, id -> click -> {
            ConfigurationSection s = plugin.tokenShop().entry(id);
            long cost = s.getLong("cost", 0);
            confirm(expensiveTokens(cost), ItemBuilder.of(s.getString("icon", "SUNFLOWER"), Material.SUNFLOWER)
                            .name(s.getString("name", id)).hideAll().build(),
                    plugin.guiText("confirm-details.tokens").replace("%item%", s.getString("name", id))
                            .replace("%cost%", Text.compact(cost)),
                    () -> plugin.tokenShop().buy(viewer, id));
        }, p -> new TokenShopMenu(plugin, viewer, p).open());
        back(() -> new MainMenu(plugin, viewer).open());
    }
}
