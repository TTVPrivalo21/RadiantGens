package dev.privalo.gens.gui.admin;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.gui.Menu;
import dev.privalo.gens.util.ItemBuilder;
import dev.privalo.gens.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/** Picks an online player (the admin first) and hands it to a callback; used by the quick delivery catalog. */
public final class PlayerPickerMenu extends Menu {

    private final Consumer<Player> picked;
    private final Runnable back;
    private final int page;

    public PlayerPickerMenu(RadiantGens plugin, Player viewer, Consumer<Player> picked, Runnable back) {
        this(plugin, viewer, picked, back, 0);
    }

    private PlayerPickerMenu(RadiantGens plugin, Player viewer, Consumer<Player> picked, Runnable back, int page) {
        super(plugin, viewer);
        this.picked = picked;
        this.back = back;
        this.page = page;
    }

    @Override
    protected String titleKey() {
        return "player-picker";
    }

    @Override
    protected int rows() {
        return 6;
    }

    @Override
    protected void build() {
        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        players.sort(Comparator.comparing((Player p) -> !p.equals(viewer)).thenComparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
        paged(players, page, player -> ItemBuilder.of(Material.PLAYER_HEAD).skull(player)
                .name("<#FFD45E>" + Text.escape(player.getName()))
                .lore(items().lines("player-picker.lore", "gens", String.valueOf(plugin.generators().count(player.getUniqueId()))))
                .build(), player -> click -> {
            if (player.isOnline()) {
                picked.accept(player);
            } else {
                open();
            }
        }, p -> new PlayerPickerMenu(plugin, viewer, picked, back, p).open());
        back(back);
    }
}
