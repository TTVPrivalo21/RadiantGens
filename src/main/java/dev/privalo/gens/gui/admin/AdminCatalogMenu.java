package dev.privalo.gens.gui.admin;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.gen.GenTier;
import dev.privalo.gens.gui.Menu;
import dev.privalo.gens.util.Inventories;
import dev.privalo.gens.util.ItemBuilder;
import dev.privalo.gens.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.IntFunction;

/**
 * Quick delivery: any generator tier, the Harvester Hoe and every Blaze sellwand, to the admin or to the
 * player chosen with the head button (slot 4). Left x1, right x16, shift x64 (stackable items only).
 */
public final class AdminCatalogMenu extends Menu {

    private record Entry(ItemStack icon, String label, IntFunction<ItemStack> give) {
    }

    private final UUID target;
    private final int page;

    /** @param target receiver (null or offline = the admin) */
    public AdminCatalogMenu(RadiantGens plugin, Player viewer, UUID target, int page) {
        super(plugin, viewer);
        this.target = target;
        this.page = page;
    }

    @Override
    protected String titleKey() {
        return "admin-catalog";
    }

    @Override
    protected String[] titlePlaceholders() {
        return new String[]{"player", receiver().getName()};
    }

    @Override
    protected int rows() {
        return 6;
    }

    private Player receiver() {
        Player player = target == null ? null : Bukkit.getPlayer(target);
        return player == null ? viewer : player;
    }

    @Override
    protected void build() {
        Player receiver = receiver();
        List<Entry> entries = new ArrayList<>();
        for (GenTier tier : plugin.registry().all()) {
            entries.add(new Entry(withHint(plugin.registry().item(tier, 1)), tier.name(), amount -> plugin.registry().item(tier, 1)));
        }
        entries.add(new Entry(withHint(plugin.hoes().create(receiver, 1)), "Harvester Hoe", amount -> plugin.hoes().create(receiver, 1)));
        for (String id : plugin.sellwands().ids()) {
            ItemStack wand = plugin.sellwands().create(id, 0);
            if (wand != null) {
                entries.add(new Entry(withHint(wand.clone()), plugin.sellwands().name(id), amount -> plugin.sellwands().create(id, 0)));
            }
        }
        paged(entries, page, Entry::icon, entry -> click -> give(entry, click), p -> new AdminCatalogMenu(plugin, viewer, target, p).open());
        set(4, ItemBuilder.of(Material.PLAYER_HEAD).skull(receiver)
                .name(plugin.guiText("admin-catalog.target-name").replace("%player%", Text.escape(receiver.getName())))
                .lore(items().lines("admin-catalog.target-lore"))
                .build(), click -> new PlayerPickerMenu(plugin, viewer, picked ->
                new AdminCatalogMenu(plugin, viewer, picked.getUniqueId(), 0).open(), this::open).open());
        back(() -> new AdminMenu(plugin, viewer).open());
    }

    private void give(Entry entry, ClickType click) {
        Player receiver = receiver();
        int amount = click.isShiftClick() ? 64 : (click.isRightClick() ? 16 : 1);
        ItemStack item = entry.give().apply(amount);
        if (item == null) {
            return;
        }
        int given = item.getMaxStackSize() == 1 ? 1 : amount;
        if (given == 1) {
            Inventories.give(receiver, item);
        } else {
            Inventories.give(receiver, item, given);
        }
        if (receiver.equals(viewer)) {
            plugin.msg().send(viewer, "admin-given-self", "amount", String.valueOf(given));
        } else {
            plugin.msg().send(viewer, "admin-given", "amount", String.valueOf(given), "item", entry.label(), "player", receiver.getName());
            plugin.msg().send(receiver, "admin-received", "amount", String.valueOf(given), "item", entry.label());
        }
    }

    private ItemStack withHint(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        List<net.kyori.adventure.text.Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
        for (String line : items().lines("admin-catalog.hint")) {
            lore.add(Text.item(line));
        }
        meta.lore(lore);
        item.setItemMeta(meta);
        item.setAmount(1);
        return item;
    }
}
