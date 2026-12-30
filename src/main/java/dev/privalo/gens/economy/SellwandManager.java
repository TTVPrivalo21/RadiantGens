package dev.privalo.gens.economy;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.data.Setting;
import dev.privalo.gens.util.Fx;
import dev.privalo.gens.util.ItemBuilder;
import dev.privalo.gens.util.Messages;
import dev.privalo.gens.util.Text;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Sellwands (sellwands.yml): a blaze rod (Material.BLAZE_ROD by default, configurable per tier) that sells
 * the contents of a container with its own multiplier on top of the player's bonuses
 * (rank × personal × hoe prestige × event × sellwand).
 * <ul>
 *   <li>Right-click a chest (double chests sell both halves), trapped chest, barrel or shulker box.</li>
 *   <li>Right-click air: sells your own inventory (use.inventory).</li>
 *   <li>Sneak + right-click: sells the dropped items around you (use.nearby), never items in protected
 *   areas nor the drops of another player's generators.</li>
 * </ul>
 * Uses live in the item's PDC (-1 = infinite) and the lore is refreshed after every use. Feedback: chat
 * summary with the multiplier breakdown, action bar, sound and particles.
 */
public final class SellwandManager implements Listener {

    private final RadiantGens plugin;
    private final Map<UUID, Long> lastUse = new HashMap<>();

    public SellwandManager(RadiantGens plugin) {
        this.plugin = plugin;
    }

    private YamlConfiguration cfg() {
        return plugin.sellwandsFile().get();
    }

    public List<String> ids() {
        ConfigurationSection tiers = cfg().getConfigurationSection("tiers");
        return tiers == null ? List.of() : new ArrayList<>(tiers.getKeys(false));
    }

    public ConfigurationSection section(String id) {
        return id == null ? null : cfg().getConfigurationSection("tiers." + id.toLowerCase(Locale.ROOT));
    }

    /** Display name of a tier (MiniMessage). */
    public String name(String id) {
        ConfigurationSection s = section(id);
        return s == null ? id : s.getString("name", id);
    }

    /** New sellwand; uses ≤ -1 = infinite, 0 = configured default. Null when the tier does not exist. */
    public ItemStack create(String id, int uses) {
        ConfigurationSection s = section(id);
        if (s == null) {
            return null;
        }
        int finalUses = uses == 0 ? s.getInt("uses", -1) : Math.max(-1, uses);
        double multiplier = Math.max(0, s.getDouble("multiplier", 1));
        String material = s.getString("material", cfg().getString("item.material", "BLAZE_ROD"));
        ItemBuilder builder = ItemBuilder.of(material, Material.BLAZE_ROD)
                .glow(s.getBoolean("glow", cfg().getBoolean("item.glow", true)))
                .hideAll()
                .pdc(plugin.keys().wandTier, PersistentDataType.STRING, id.toLowerCase(Locale.ROOT))
                .pdc(plugin.keys().wandUses, PersistentDataType.INTEGER, finalUses)
                .pdc(plugin.keys().wandMultiplier, PersistentDataType.DOUBLE, multiplier);
        int model = s.getInt("custom-model-data", 0);
        if (model > 0) {
            builder.modelData(model);
        }
        ItemStack item = builder.build();
        refreshLore(item);
        return item;
    }

    public boolean isWand(ItemStack item) {
        return item != null && item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(plugin.keys().wandTier);
    }

    private String usesText(int uses) {
        return uses < 0 ? cfg().getString("item.infinite-text", "∞") : Text.compact(uses);
    }

    private void refreshLore(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        String id = pdc.get(plugin.keys().wandTier, PersistentDataType.STRING);
        ConfigurationSection s = section(id);
        int uses = pdc.getOrDefault(plugin.keys().wandUses, PersistentDataType.INTEGER, -1);
        double multiplier = pdc.getOrDefault(plugin.keys().wandMultiplier, PersistentDataType.DOUBLE, 1.0);
        int maxUses = s == null ? uses : s.getInt("uses", -1);
        meta.displayName(Text.item(s == null ? "<#FFB020>Sellwand" : s.getString("name", "<#FFB020>Sellwand")));
        List<String> lore = new ArrayList<>();
        for (String line : cfg().getStringList("item.lore")) {
            if (line.contains("%tier_lore%")) {
                if (s != null) {
                    lore.addAll(s.getStringList("lore"));
                }
                continue;
            }
            lore.add(Messages.apply(line, "uses", usesText(uses), "max_uses", usesText(maxUses),
                    "multiplier", Text.number(multiplier)));
        }
        meta.lore(Text.items(lore));
        item.setItemMeta(meta);
    }

    // ── use ──

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.RIGHT_CLICK_AIR) {
            return;
        }
        ItemStack item = event.getItem();
        if (!isWand(item)) {
            return;
        }
        Player player = event.getPlayer();
        Block block = event.getClickedBlock();
        Container container = action == Action.RIGHT_CLICK_BLOCK && block != null && block.getState(false) instanceof Container c
                && allowedContainer(block.getType()) ? c : null;
        boolean nearby = player.isSneaking() && cfg().getBoolean("use.nearby.enabled", true);
        boolean inventory = action == Action.RIGHT_CLICK_AIR && !nearby && cfg().getBoolean("use.inventory.enabled", true);
        if (container == null && !nearby && !inventory) {
            return;
        }
        if (action == Action.RIGHT_CLICK_AIR && event.useItemInHand() == Event.Result.DENY) {
            return; // another plugin forbids using items here (a duel, for example)
        }
        event.setCancelled(true);
        if (!player.hasPermission("radiantgens.sellwand")) {
            plugin.msg().send(player, "no-permission");
            return;
        }
        long now = System.currentTimeMillis();
        Long last = lastUse.get(player.getUniqueId());
        if (last != null && now - last < Math.max(100, cfg().getLong("use.cooldown-ms", 600))) {
            plugin.msg().sendBar(player, "sellwand-cooldown");
            return;
        }
        lastUse.put(player.getUniqueId(), now);
        if (!plugin.vault().available()) {
            plugin.msg().send(player, "no-economy");
            return;
        }
        double wandMultiplier = item.getItemMeta().getPersistentDataContainer()
                .getOrDefault(plugin.keys().wandMultiplier, PersistentDataType.DOUBLE, 1.0);
        SellService.Sale sale;
        Location at;
        if (container != null) {
            boolean bypass = player.hasPermission("radiantgens.bypass.protection");
            if (!bypass && (event.useInteractedBlock() == Event.Result.DENY || !plugin.protection().canBuild(player, block))) {
                plugin.msg().send(player, "protected-area");
                return;
            }
            Inventory contents = container.getInventory(); // a double chest returns both halves
            sale = plugin.sell().sellInventory(player, contents, 0, contents.getSize(), wandMultiplier, false);
            at = block.getLocation().add(0.5, 1.0, 0.5);
            if (sale.failed()) {
                plugin.msg().send(player, "sell-failed");
                return;
            }
            if (sale.empty()) {
                plugin.msg().send(player, "sellwand-nothing");
                return;
            }
        } else if (nearby) {
            sale = plugin.sell().sellEntities(player, nearbyItems(player), wandMultiplier);
            at = player.getLocation().add(0, 1.0, 0);
            if (sale.failed()) {
                plugin.msg().send(player, "sell-failed");
                return;
            }
            if (sale.empty()) {
                plugin.msg().send(player, "sellwand-nothing-nearby",
                        "radius", Text.number(cfg().getDouble("use.nearby.radius", 6)));
                return;
            }
        } else {
            // the wand itself (and every protected RadiantGens item) is never sold
            sale = plugin.sell().sellInventory(player, player.getInventory(), 0, 36, wandMultiplier, false);
            at = player.getLocation().add(0, 1.0, 0);
            if (sale.failed()) {
                plugin.msg().send(player, "sell-failed");
                return;
            }
            if (sale.empty()) {
                plugin.msg().send(player, "sellwand-nothing-inventory");
                return;
            }
        }
        int left = consumeUse(player, item);
        feedback(player, sale, wandMultiplier, left, at);
    }

    private boolean allowedContainer(Material type) {
        String name = type.name();
        for (String allowed : cfg().getStringList("use.containers")) {
            String key = allowed.toUpperCase(Locale.ROOT);
            if (name.equals(key) || ("SHULKER_BOX".equals(key) && name.endsWith("SHULKER_BOX"))) {
                return true;
            }
        }
        return false;
    }

    /** Dropped items around the player that they may sell (protection and generator ownership respected). */
    private List<Item> nearbyItems(Player player) {
        double radius = Math.max(1, Math.min(32, cfg().getDouble("use.nearby.radius", 6)));
        boolean bypass = player.hasPermission("radiantgens.bypass.protection");
        String self = player.getUniqueId().toString();
        List<Item> result = new ArrayList<>();
        for (Item entity : player.getWorld().getNearbyEntitiesByType(Item.class, player.getLocation(), radius)) {
            if (bypass) {
                result.add(entity);
                continue;
            }
            String owner = entity.getPersistentDataContainer().get(plugin.keys().dropOwner, PersistentDataType.STRING);
            if (owner != null && !owner.equals(self)) {
                continue;
            }
            if (entity.getOwner() != null && !entity.getOwner().equals(player.getUniqueId())) {
                continue;
            }
            if (plugin.protection().canBuild(player, entity.getLocation().getBlock())) {
                result.add(entity);
            }
        }
        return result;
    }

    /** Spends one use; returns the uses left (-1 = infinite, 0 = the wand broke). */
    private int consumeUse(Player player, ItemStack item) {
        int uses = item.getItemMeta().getPersistentDataContainer().getOrDefault(plugin.keys().wandUses, PersistentDataType.INTEGER, -1);
        if (uses < 0) {
            return -1;
        }
        uses = Math.max(0, uses - 1);
        if (uses == 0) {
            item.setAmount(item.getAmount() - 1);
            plugin.msg().send(player, "sellwand-broken");
            if (plugin.data().get(player).setting(Setting.SOUNDS)) {
                Fx.sound(player, cfg().getString("feedback.break-sound", ""));
            }
            return 0;
        }
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(plugin.keys().wandUses, PersistentDataType.INTEGER, uses);
        item.setItemMeta(meta);
        refreshLore(item);
        return uses;
    }

    private void feedback(Player player, SellService.Sale sale, double wandMultiplier, int usesLeft, Location at) {
        SellService.Breakdown b = plugin.sell().breakdown(player);
        String[] kv = {
                "items", Text.compact(sale.items()),
                "money", plugin.money(sale.money()),
                "multiplier", Text.number(sale.multiplier()),
                "wand", Text.number(wandMultiplier),
                "base", Text.number(b.base()),
                "rank", Text.number(b.rank()),
                "personal", Text.number(b.personal()),
                "prestige", Text.number(b.prestige()),
                "event", Text.number(b.event()),
                "uses", usesLeft < 0 ? cfg().getString("item.infinite-text", "∞") : Text.compact(usesLeft)};
        if (cfg().getBoolean("feedback.chat", true)) {
            plugin.msg().send(player, "sellwand-sold", kv);
            if (cfg().getBoolean("feedback.breakdown", true)) {
                plugin.msg().send(player, "sellwand-breakdown", kv);
            }
        }
        if (cfg().getBoolean("feedback.actionbar", true)) {
            plugin.msg().sendBar(player, "sellwand-actionbar", kv);
        }
        if (plugin.data().get(player).setting(Setting.SOUNDS)) {
            Fx.sound(player, cfg().getString("feedback.sound", ""));
        }
        particles(at);
    }

    private void particles(Location at) {
        String name = cfg().getString("feedback.particle", "HAPPY_VILLAGER");
        int count = Math.max(0, Math.min(200, cfg().getInt("feedback.particle-count", 24)));
        if (name == null || name.isBlank() || count == 0 || at.getWorld() == null) {
            return;
        }
        Particle particle;
        try {
            particle = Particle.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return;
        }
        if (particle.getDataType() == Void.class) {
            at.getWorld().spawnParticle(particle, at, count, 0.4, 0.4, 0.4, 0.02);
        }
    }

    public void forget(UUID uuid) {
        lastUse.remove(uuid);
    }
}
