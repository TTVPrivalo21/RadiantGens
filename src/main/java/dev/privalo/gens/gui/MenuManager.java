package dev.privalo.gens.gui;

import dev.privalo.gens.RadiantGens;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Protects every RadiantGens GUI: any click or drag while one is open is cancelled (top and bottom
 * inventory, shift-clicks, number keys, double clicks), actions run one tick later with an anti-spam
 * cooldown, and the state is cleared when the inventory closes or the player leaves.
 */
public final class MenuManager implements Listener {

    private final RadiantGens plugin;
    private final Items items;
    private final Map<UUID, Menu> open = new HashMap<>();
    private final Map<UUID, Long> lastClick = new HashMap<>();

    public MenuManager(RadiantGens plugin) {
        this.plugin = plugin;
        this.items = new Items(plugin);
    }

    public Items items() {
        return items;
    }

    /** Menu the player has open right now, or null. */
    public Menu viewing(Player player) {
        Menu menu = open.get(player.getUniqueId());
        return menu != null && menuOf(player.getOpenInventory().getTopInventory()) == menu ? menu : null;
    }

    void track(Player player, Menu menu) {
        open.put(player.getUniqueId(), menu);
    }

    public void closeAll() {
        for (UUID uuid : new ArrayList<>(open.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                player.closeInventory();
            }
        }
        open.clear();
        lastClick.clear();
    }

    private static Menu menuOf(Inventory inventory) {
        return inventory != null && inventory.getHolder(false) instanceof Menu menu ? menu : null;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent event) {
        Menu menu = menuOf(event.getView().getTopInventory());
        if (menu == null) {
            return;
        }
        event.setCancelled(true);
        int slot = event.getRawSlot();
        if (!(event.getWhoClicked() instanceof Player player) || slot < 0 || slot >= event.getView().getTopInventory().getSize()) {
            return;
        }
        ClickType type = event.getClick();
        if (type == ClickType.DOUBLE_CLICK || type == ClickType.NUMBER_KEY || type == ClickType.DROP
                || type == ClickType.CONTROL_DROP || type == ClickType.SWAP_OFFHAND) {
            return;
        }
        long now = System.currentTimeMillis();
        long cooldown = Math.max(50, plugin.guiFile().get().getLong("click-cooldown-ms", 200));
        Long last = lastClick.get(player.getUniqueId());
        if (last != null && now - last < cooldown) {
            return;
        }
        lastClick.put(player.getUniqueId(), now);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && menuOf(player.getOpenInventory().getTopInventory()) == menu) {
                menu.click(slot, type);
            }
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent event) {
        if (menuOf(event.getView().getTopInventory()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onMove(InventoryMoveItemEvent event) {
        if (menuOf(event.getSource()) != null || menuOf(event.getDestination()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        Menu menu = menuOf(event.getInventory());
        if (menu != null && open.get(event.getPlayer().getUniqueId()) == menu) {
            open.remove(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        open.remove(event.getPlayer().getUniqueId());
        lastClick.remove(event.getPlayer().getUniqueId());
    }
}
