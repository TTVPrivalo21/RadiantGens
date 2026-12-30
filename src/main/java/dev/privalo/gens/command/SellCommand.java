package dev.privalo.gens.command;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.economy.SellService;
import dev.privalo.gens.util.Text;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

/** /sell [hand|all]: sells generator drops and worth.yml items with every active multiplier. */
public final class SellCommand implements TabExecutor {

    private final RadiantGens plugin;

    public SellCommand(RadiantGens plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.msg().send(sender, "players-only");
            return true;
        }
        if (!player.hasPermission("radiantgens.sell")) {
            plugin.msg().send(player, "no-permission");
            return true;
        }
        if (!plugin.vault().available()) {
            plugin.msg().send(player, "no-economy");
            return true;
        }
        String mode = args.length == 0 ? plugin.getConfig().getString("sell.default-mode", "all") : args[0].toLowerCase(Locale.ROOT);
        SellService.Sale sale = mode.equals("hand")
                ? plugin.sell().sellHand(player)
                // storage contents only (0-35): armour and off-hand are never sold
                : plugin.sell().sellInventory(player, player.getInventory(), 0, 36, 1);
        if (sale.failed()) {
            plugin.msg().send(player, "sell-failed");
            return true;
        }
        if (sale.empty()) {
            plugin.msg().send(player, "sell-nothing");
            return true;
        }
        plugin.msg().send(player, "sold", "items", Text.compact(sale.items()), "money", plugin.money(sale.money()),
                "multiplier", Text.number(sale.multiplier()));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? GensCommand.filter(List.of("all", "hand"), args[0]) : List.of();
    }
}
