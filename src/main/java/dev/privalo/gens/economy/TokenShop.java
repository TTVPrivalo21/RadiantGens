package dev.privalo.gens.economy;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.data.PlayerData;
import dev.privalo.gens.data.Setting;
import dev.privalo.gens.gen.GenTier;
import dev.privalo.gens.util.Fx;
import dev.privalo.gens.util.Inventories;
import dev.privalo.gens.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Token shop (hoes.yml → token-shop.items). Each entry costs tokens and grants a list of rewards:
 * {@code slots:N}, {@code multiplier:0.05}, {@code sellwand:<tier>:<uses>}, {@code generator:<tier>:<amount>},
 * {@code money:N} and {@code command:<console command with %player%>}.
 */
public final class TokenShop {

    private final RadiantGens plugin;

    public TokenShop(RadiantGens plugin) {
        this.plugin = plugin;
    }

    public List<String> ids() {
        ConfigurationSection items = plugin.hoesFile().get().getConfigurationSection("token-shop.items");
        return items == null ? List.of() : new ArrayList<>(items.getKeys(false));
    }

    public ConfigurationSection entry(String id) {
        return plugin.hoesFile().get().getConfigurationSection("token-shop.items." + id);
    }

    public boolean buy(Player player, String id) {
        ConfigurationSection entry = entry(id);
        if (entry == null) {
            return false;
        }
        String permission = entry.getString("permission", "");
        if (!permission.isEmpty() && !player.hasPermission(permission)) {
            plugin.msg().send(player, "no-permission");
            return false;
        }
        long cost = Math.max(0, entry.getLong("cost", 0));
        PlayerData data = plugin.data().get(player);
        if (!data.takeTokens(cost)) {
            plugin.msg().send(player, "not-enough-tokens", "cost", Text.compact(cost));
            return false;
        }
        for (String reward : entry.getStringList("rewards")) {
            apply(player, data, reward);
        }
        plugin.msg().send(player, "token-shop-bought", "item", entry.getString("name", id), "cost", Text.compact(cost));
        if (data.setting(Setting.SOUNDS)) {
            Fx.sound(player, plugin.getConfig().getString("sounds.buy", ""));
        }
        return true;
    }

    private void apply(Player player, PlayerData data, String reward) {
        String[] parts = reward.split(":", 2);
        String type = parts[0].trim().toLowerCase(Locale.ROOT);
        String value = parts.length > 1 ? parts[1].trim() : "";
        try {
            switch (type) {
                case "slots" -> data.setExtraSlots(data.extraSlots() + Integer.parseInt(value));
                case "multiplier" -> data.setMultiplier(data.multiplier() + Double.parseDouble(value));
                case "money" -> plugin.vault().deposit(player, Double.parseDouble(value));
                case "sellwand" -> {
                    String[] wand = value.split(":");
                    ItemStack item = plugin.sellwands().create(wand[0], wand.length > 1 ? Integer.parseInt(wand[1]) : 0);
                    if (item != null) {
                        Inventories.give(player, item);
                    }
                }
                case "generator" -> {
                    String[] gen = value.split(":");
                    GenTier tier = plugin.registry().find(gen[0]);
                    if (tier != null) {
                        Inventories.give(player, plugin.registry().item(tier, 1), gen.length > 1 ? Integer.parseInt(gen[1]) : 1);
                    }
                }
                case "command" -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), value.replace("%player%", player.getName()));
                default -> plugin.getLogger().warning("token-shop: recompensa desconocida '" + reward + "'.");
            }
        } catch (NumberFormatException ex) {
            plugin.getLogger().warning("token-shop: número inválido en '" + reward + "'.");
        }
    }
}
