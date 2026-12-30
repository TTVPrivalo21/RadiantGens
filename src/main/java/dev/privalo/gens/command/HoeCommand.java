package dev.privalo.gens.command;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.gui.HoeMenu;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.List;

/** /hoe: opens the upgrade menu of the harvester hoe held in the main hand. */
public final class HoeCommand implements TabExecutor {

    private final RadiantGens plugin;

    public HoeCommand(RadiantGens plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.msg().send(sender, "players-only");
            return true;
        }
        if (!player.hasPermission("radiantgens.hoe")) {
            plugin.msg().send(player, "no-permission");
            return true;
        }
        if (!plugin.hoes().isHoe(player.getInventory().getItemInMainHand())) {
            plugin.msg().send(player, "hoe-not-holding");
            return true;
        }
        new HoeMenu(plugin, player).open();
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }
}
