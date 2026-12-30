package dev.privalo.gens.hoe;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.data.PlayerData;
import dev.privalo.gens.data.Setting;
import dev.privalo.gens.gui.HoeMenu;
import dev.privalo.gens.util.Fx;
import dev.privalo.gens.util.Inventories;
import dev.privalo.gens.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Harvesting with a harvester hoe: mature crops are harvested and replanted (sugar cane, bamboo and cactus
 * keep their base block), immature crops are protected, drops go to the inventory or are auto-sold, and every
 * crop gives hoe XP, tokens, money and enchant procs. Area Harvester repeats the harvest on the surrounding
 * square, checking WorldGuard / RadiantClaims / other protections for every extra block.
 * Shift + right-click with the hoe opens its upgrade menu.
 */
public final class HoeListener implements Listener {

    private static final Set<Material> STACKED = Set.of(Material.SUGAR_CANE, Material.BAMBOO, Material.CACTUS);
    private static final Set<Material> SINGLE = Set.of(Material.MELON, Material.PUMPKIN);

    private final RadiantGens plugin;
    private final PlacedCrops placed;

    public HoeListener(RadiantGens plugin, PlacedCrops placed) {
        this.plugin = plugin;
        this.placed = placed;
    }

    /** Totals of one break (center + area). */
    private static final class Harvest {
        int crops;
        double xp;
        long tokens;
        double money;
        double sold;
        final List<ItemStack> items = new ArrayList<>();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onOpenMenu(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !event.getPlayer().isSneaking()
                || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        if (!plugin.hoes().isHoe(event.getItem())) {
            return;
        }
        event.setCancelled(true);
        if (event.getPlayer().hasPermission("radiantgens.hoe")) {
            new HoeMenu(plugin, event.getPlayer()).open();
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (plugin.protection().probing(player)) {
            return;
        }
        ItemStack hoe = player.getInventory().getItemInMainHand();
        HoeData data = plugin.hoes().read(hoe);
        if (data == null) {
            return;
        }
        Block block = event.getBlock();
        ConfigurationSection crop = crop(block.getType());
        if (crop == null || plugin.generators().at(block) != null) {
            return;
        }
        event.setCancelled(true);
        if (!player.hasPermission("radiantgens.hoe")) {
            plugin.msg().send(player, "no-permission");
            return;
        }
        if (!plugin.hoes().canUse(player, data)) {
            plugin.msg().send(player, "hoe-not-owner", "owner", Text.escape(data.ownerName()));
            return;
        }
        Harvest harvest = new Harvest();
        if (!harvestOne(player, block, data, harvest)) {
            if (!plugin.hoesFile().get().getBoolean("harvest.protect-immature", true)) {
                event.setCancelled(false);
            }
            return;
        }
        int area = data.enchant(HoeEnchant.AREA_HARVESTER);
        if (area > 0 && plugin.hoes().enabled(HoeEnchant.AREA_HARVESTER)) {
            harvestArea(player, block, data, harvest, area);
        }
        finish(player, hoe, data, harvest);
    }

    private ConfigurationSection crop(Material type) {
        return plugin.hoesFile().get().getConfigurationSection("crops." + type.name());
    }

    private void harvestArea(Player player, Block center, HoeData data, Harvest harvest, int level) {
        int radius = level * Math.max(1, plugin.hoes().enchant(HoeEnchant.AREA_HARVESTER).getInt("radius-per-level", 1));
        int cap = plugin.hoesFile().get().getInt("harvest.max-area-blocks", 121);
        int done = 0;
        for (int dx = -radius; dx <= radius && done < cap; dx++) {
            for (int dz = -radius; dz <= radius && done < cap; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                Block block = center.getRelative(dx, 0, dz);
                if (crop(block.getType()) == null || plugin.generators().at(block) != null) {
                    continue;
                }
                if (!plugin.protection().canBreak(player, block)) {
                    continue;
                }
                if (harvestOne(player, block, data, harvest)) {
                    done++;
                }
            }
        }
    }

    /** Harvests one crop block; returns false when there was nothing (mature) to harvest. */
    private boolean harvestOne(Player player, Block block, HoeData data, Harvest harvest) {
        Material type = block.getType();
        ConfigurationSection crop = crop(type);
        if (crop == null) {
            return false;
        }
        ItemStack tool = player.getInventory().getItemInMainHand();
        List<ItemStack> drops = new ArrayList<>();
        // blocks a player placed only give themselves back: no boost, XP, tokens, money or keys
        List<ItemStack> returned = new ArrayList<>();
        int units = 0;
        if (STACKED.contains(type)) {
            Block base = block;
            while (base.getRelative(BlockFace.DOWN).getType() == type) {
                base = base.getRelative(BlockFace.DOWN);
            }
            List<Block> above = new ArrayList<>();
            Block cursor = base.getRelative(BlockFace.UP);
            while (cursor.getType() == type && above.size() < 32) {
                above.add(cursor);
                cursor = cursor.getRelative(BlockFace.UP);
            }
            if (above.isEmpty()) {
                return false;
            }
            for (int i = above.size() - 1; i >= 0; i--) {
                Block part = above.get(i);
                if (placed.consume(part)) {
                    returned.addAll(part.getDrops(tool, player));
                } else {
                    drops.addAll(part.getDrops(tool, player));
                    units++;
                }
                part.setType(Material.AIR, false);
            }
        } else if (SINGLE.contains(type)) {
            if (placed.consume(block)) {
                returned.addAll(block.getDrops(tool, player));
            } else {
                drops.addAll(block.getDrops(tool, player));
                units = 1;
            }
            block.setType(Material.AIR);
        } else {
            BlockData blockData = block.getBlockData();
            if (!(blockData instanceof Ageable ageable) || ageable.getAge() < ageable.getMaximumAge()) {
                return false;
            }
            drops.addAll(block.getDrops(tool, player));
            if (plugin.hoesFile().get().getBoolean("harvest.replant", true)) {
                if (plugin.hoesFile().get().getBoolean("harvest.consume-seed", false)) {
                    consumeSeed(drops, type);
                }
                // sweet berries keep their bush at age 1, everything else restarts at 0 (facing is kept)
                ageable.setAge(type == Material.SWEET_BERRY_BUSH ? 1 : 0);
                block.setBlockData(ageable, false);
            } else {
                block.setType(Material.AIR);
            }
            units = 1;
        }
        applyBoost(drops, data);
        harvest.items.addAll(drops);
        harvest.items.addAll(returned);
        harvest.crops += units;
        harvest.xp += crop.getDouble("xp", 1) * units * plugin.hoes().xpBonus(data);
        harvest.money += crop.getDouble("money", 0) * units;
        rollTokens(crop, data, harvest, units);
        rollKeys(player, data, units);
        return true;
    }

    private static void consumeSeed(List<ItemStack> drops, Material crop) {
        Material seed = switch (crop) {
            case WHEAT -> Material.WHEAT_SEEDS;
            case BEETROOTS -> Material.BEETROOT_SEEDS;
            case CARROTS -> Material.CARROT;
            case POTATOES -> Material.POTATO;
            case NETHER_WART -> Material.NETHER_WART;
            case COCOA -> Material.COCOA_BEANS;
            default -> null;
        };
        if (seed == null) {
            return;
        }
        for (ItemStack drop : drops) {
            if (drop.getType() == seed && drop.getAmount() > 0) {
                drop.setAmount(drop.getAmount() - 1);
                return;
            }
        }
    }

    /** Harvest Boost: each stack × (1 + level × bonus), the fractional part rolled as a chance. */
    private void applyBoost(List<ItemStack> drops, HoeData data) {
        int level = data.enchant(HoeEnchant.HARVEST_BOOST);
        if (level <= 0 || !plugin.hoes().enabled(HoeEnchant.HARVEST_BOOST)) {
            return;
        }
        double factor = 1 + level * plugin.hoes().enchant(HoeEnchant.HARVEST_BOOST).getDouble("bonus-per-level", 0.05);
        for (ItemStack drop : drops) {
            double exact = drop.getAmount() * factor;
            int amount = (int) exact;
            if (ThreadLocalRandom.current().nextDouble() < exact - amount) {
                amount++;
            }
            drop.setAmount(Math.max(0, Math.min(amount, 6400)));
        }
    }

    private void rollTokens(ConfigurationSection crop, HoeData data, Harvest harvest, int units) {
        double chance = crop.getDouble("token-chance", 0.02);
        int finder = data.enchant(HoeEnchant.TOKEN_FINDER);
        ConfigurationSection enchant = plugin.hoes().enchant(HoeEnchant.TOKEN_FINDER);
        if (finder > 0 && plugin.hoes().enabled(HoeEnchant.TOKEN_FINDER)) {
            chance += finder * enchant.getDouble("chance-per-level", 0.002);
        }
        long perProc = Math.max(1, crop.getLong("tokens", 1)) + (finder > 0 ? enchant.getLong("tokens", 0) : 0);
        for (int i = 0; i < units; i++) {
            if (ThreadLocalRandom.current().nextDouble() < chance) {
                harvest.tokens += Math.round(perProc * plugin.hoes().tokenBonus(data));
            }
        }
    }

    private void rollKeys(Player player, HoeData data, int units) {
        int level = data.enchant(HoeEnchant.KEY_FINDER);
        if (level <= 0 || !plugin.hoes().enabled(HoeEnchant.KEY_FINDER)) {
            return;
        }
        ConfigurationSection enchant = plugin.hoes().enchant(HoeEnchant.KEY_FINDER);
        double chance = level * enchant.getDouble("chance-per-level", 0.0005);
        List<String> commands = enchant.getStringList("commands");
        if (commands.isEmpty()) {
            return;
        }
        for (int i = 0; i < units; i++) {
            if (ThreadLocalRandom.current().nextDouble() >= chance) {
                continue;
            }
            String command = commands.get(ThreadLocalRandom.current().nextInt(commands.size()));
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.replace("%player%", player.getName()));
            plugin.msg().send(player, "hoe-key-found");
        }
    }

    private void finish(Player player, ItemStack hoe, HoeData data, Harvest harvest) {
        PlayerData pd = plugin.data().get(player);
        int autoSell = data.enchant(HoeEnchant.AUTO_SELL);
        if (autoSell > 0 && plugin.hoes().enabled(HoeEnchant.AUTO_SELL) && plugin.vault().available()) {
            double bonus = 1 + (autoSell - 1) * plugin.hoes().enchant(HoeEnchant.AUTO_SELL).getDouble("bonus-per-level", 0.05);
            List<ItemStack> unsold = new ArrayList<>();
            for (ItemStack item : harvest.items) {
                double value = plugin.sell().autoSellValue(player, item) * bonus;
                if (value > 0) {
                    harvest.sold += value;
                } else {
                    unsold.add(item);
                }
            }
            harvest.items.clear();
            harvest.items.addAll(unsold);
        }
        giveAll(player, harvest.items);
        double money = harvest.money + harvest.sold;
        if (money > 0 && plugin.vault().available()) {
            plugin.sell().queue(player.getUniqueId(), money, 0);
        }
        if (harvest.tokens > 0) {
            pd.addTokens(harvest.tokens);
        }
        data.harvested += harvest.crops;
        data.tokens += harvest.tokens;
        int levels = plugin.hoes().addXp(data, harvest.xp);
        plugin.hoes().write(hoe, data);
        if (levels > 0) {
            plugin.msg().send(player, "hoe-level-up", "level", String.valueOf(data.level()));
            if (pd.setting(Setting.SOUNDS)) {
                Fx.sound(player, plugin.getConfig().getString("sounds.level-up", ""));
            }
        } else if (pd.setting(Setting.SOUNDS)) {
            Fx.sound(player, plugin.hoesFile().get().getString("harvest.sound", ""));
        }
        if (pd.setting(Setting.HARVEST_ACTIONBAR)) {
            plugin.msg().sendBar(player, "hoe-actionbar", "crops", String.valueOf(harvest.crops),
                    "xp", Text.number(harvest.xp), "tokens", Text.compact(harvest.tokens), "money", Text.compact(money),
                    "level", String.valueOf(data.level()), "percent", plugin.hoes().placeholders("%percent%", data));
        }
    }

    private static void giveAll(Player player, Collection<ItemStack> items) {
        for (ItemStack item : items) {
            if (item.getAmount() <= 0) {
                continue;
            }
            int left = item.getAmount();
            int max = Math.max(1, item.getMaxStackSize());
            while (left > 0) {
                ItemStack part = item.clone();
                part.setAmount(Math.min(max, left));
                left -= part.getAmount();
                Inventories.give(player, part);
            }
        }
    }
}
