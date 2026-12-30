package dev.privalo.gens.command;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.event.EventManager;
import dev.privalo.gens.event.EventType;
import dev.privalo.gens.gen.GenTier;
import dev.privalo.gens.gui.HoeMenu;
import dev.privalo.gens.gui.MainMenu;
import dev.privalo.gens.gui.MyGensMenu;
import dev.privalo.gens.gui.SettingsMenu;
import dev.privalo.gens.gui.ShopMenu;
import dev.privalo.gens.gui.TokenShopMenu;
import dev.privalo.gens.gui.TopMenu;
import dev.privalo.gens.gui.UpgradeMenu;
import dev.privalo.gens.gui.admin.AdminMenu;
import dev.privalo.gens.util.Durations;
import dev.privalo.gens.util.Inventories;
import dev.privalo.gens.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * /gens [shop|upgrade|list|hoe|tokens|settings|top|help] and
 * /gens admin &lt;gui|givegen|givehoe|givesellwand|tokens|slots|event|reload&gt;.
 */
public final class GensCommand implements TabExecutor {

    private static final List<String> PLAYER_SUBS = List.of("shop", "upgrade", "list", "hoe", "tokens", "settings", "top", "help");
    private static final List<String> ADMIN_SUBS = List.of("gui", "givegen", "givehoe", "givesellwand", "tokens", "slots", "event", "reload");

    private final RadiantGens plugin;

    public GensCommand(RadiantGens plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("admin")) {
            if (!sender.hasPermission("radiantgens.admin")) {
                plugin.msg().send(sender, "no-permission");
                return true;
            }
            admin(sender, args);
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("help")) {
            plugin.msg().sendPlain(sender, "help");
            if (sender.hasPermission("radiantgens.admin")) {
                plugin.msg().sendPlain(sender, "help-admin");
            }
            return true;
        }
        if (!(sender instanceof Player player)) {
            plugin.msg().send(sender, "players-only");
            return true;
        }
        if (!player.hasPermission("radiantgens.use")) {
            plugin.msg().send(player, "no-permission");
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "" -> new MainMenu(plugin, player).open();
            case "shop" -> new ShopMenu(plugin, player, 0).open();
            case "upgrade" -> new UpgradeMenu(plugin, player, 0).open();
            case "list" -> new MyGensMenu(plugin, player, player.getUniqueId(), player.getName(), 0).open();
            case "settings" -> new SettingsMenu(plugin, player).open();
            case "top" -> new TopMenu(plugin, player, 0).open();
            case "tokens" -> {
                plugin.msg().send(player, "tokens-balance", "tokens", Text.compact(plugin.data().get(player).tokens()));
                new TokenShopMenu(plugin, player, 0).open();
            }
            case "hoe" -> {
                if (plugin.hoes().isHoe(player.getInventory().getItemInMainHand())) {
                    new HoeMenu(plugin, player).open();
                } else {
                    plugin.msg().send(player, "hoe-not-holding");
                }
            }
            default -> plugin.msg().send(player, "unknown-command");
        }
        return true;
    }

    // ── admin ──

    private void admin(CommandSender sender, String[] args) {
        String sub = args.length < 2 ? "gui" : args[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "gui" -> {
                if (sender instanceof Player player) {
                    new AdminMenu(plugin, player).open();
                } else {
                    plugin.msg().send(sender, "players-only");
                }
            }
            case "givegen" -> giveGen(sender, args);
            case "givehoe" -> giveHoe(sender, args);
            case "givesellwand" -> giveWand(sender, args);
            case "tokens" -> tokens(sender, args);
            case "slots" -> slots(sender, args);
            case "event" -> event(sender, args);
            case "reload" -> plugin.msg().send(sender, "reloaded", "ms", String.valueOf(plugin.reload()));
            default -> plugin.msg().sendPlain(sender, "help-admin");
        }
    }

    private Player online(CommandSender sender, String name) {
        Player player = Bukkit.getPlayerExact(name);
        if (player == null) {
            plugin.msg().send(sender, "player-not-found", "player", name);
        }
        return player;
    }

    private static int number(String text, int fallback) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private void giveGen(CommandSender sender, String[] args) {
        if (args.length < 4) {
            plugin.msg().send(sender, "usage", "usage", "/gens admin givegen <jugador> <tier> [cantidad]");
            return;
        }
        Player target = online(sender, args[2]);
        if (target == null) {
            return;
        }
        GenTier tier = plugin.registry().find(args[3]);
        if (tier == null) {
            plugin.msg().send(sender, "tier-not-found", "tier", args[3]);
            return;
        }
        int amount = Math.max(1, Math.min(2304, args.length > 4 ? number(args[4], 1) : 1));
        Inventories.give(target, plugin.registry().item(tier, 1), amount);
        plugin.msg().send(sender, "admin-given", "item", tier.name(), "player", target.getName(), "amount", String.valueOf(amount));
    }

    private void giveHoe(CommandSender sender, String[] args) {
        if (args.length < 3) {
            plugin.msg().send(sender, "usage", "usage", "/gens admin givehoe <jugador> [nivel]");
            return;
        }
        Player target = online(sender, args[2]);
        if (target == null) {
            return;
        }
        int level = args.length > 3 ? number(args[3], 1) : 1;
        Inventories.give(target, plugin.hoes().create(target, level));
        plugin.msg().send(sender, "admin-given", "item", "Harvester Hoe", "player", target.getName(), "amount", "1");
    }

    private void giveWand(CommandSender sender, String[] args) {
        if (args.length < 4) {
            plugin.msg().send(sender, "usage", "usage", "/gens admin givesellwand <jugador> <tier> [usos]");
            return;
        }
        Player target = online(sender, args[2]);
        if (target == null) {
            return;
        }
        int uses = args.length > 4 ? number(args[4], 0) : 0;
        ItemStack wand = plugin.sellwands().create(args[3], uses);
        if (wand == null) {
            plugin.msg().send(sender, "sellwand-not-found", "tier", args[3]);
            return;
        }
        Inventories.give(target, wand);
        plugin.msg().send(sender, "admin-given", "item", "Sellwand " + args[3], "player", target.getName(), "amount", "1");
    }

    /** Resolves an online or known offline player and edits their data (loaded asynchronously if offline). */
    private void editPlayer(CommandSender sender, String name, Consumer<dev.privalo.gens.data.PlayerData> action) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            plugin.data().edit(online.getUniqueId(), online.getName(), action);
            return;
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayerIfCached(name);
        if (offline == null || !offline.hasPlayedBefore()) {
            plugin.msg().send(sender, "player-not-found", "player", name);
            return;
        }
        plugin.data().edit(offline.getUniqueId(), offline.getName() == null ? name : offline.getName(), action);
    }

    private void tokens(CommandSender sender, String[] args) {
        if (args.length < 5) {
            plugin.msg().send(sender, "usage", "usage", "/gens admin tokens <give|set|take> <jugador> <cantidad> [-s]");
            return;
        }
        String mode = args[2].toLowerCase(Locale.ROOT);
        long amount;
        try {
            amount = Math.max(0, Long.parseLong(args[4]));
        } catch (NumberFormatException ex) {
            plugin.msg().send(sender, "invalid-number", "value", args[4]);
            return;
        }
        boolean silent = args.length > 5 && args[5].equalsIgnoreCase("-s");
        if (!List.of("give", "set", "take").contains(mode)) {
            plugin.msg().send(sender, "usage", "usage", "/gens admin tokens <give|set|take> <jugador> <cantidad> [-s]");
            return;
        }
        editPlayer(sender, args[3], data -> {
            switch (mode) {
                case "give" -> data.addTokens(amount);
                case "set" -> data.setTokens(amount);
                default -> data.setTokens(data.tokens() - amount);
            }
            if (silent) {
                return;
            }
            plugin.msg().send(sender, "admin-tokens", "player", data.name(), "tokens", Text.compact(data.tokens()));
            Player target = Bukkit.getPlayer(data.uuid());
            if (target != null && mode.equals("give") && sender != target) {
                plugin.msg().send(target, "tokens-received", "amount", Text.compact(amount));
            }
        });
    }

    private void slots(CommandSender sender, String[] args) {
        if (args.length < 5) {
            plugin.msg().send(sender, "usage", "usage", "/gens admin slots <add|set> <jugador> <cantidad>");
            return;
        }
        String mode = args[2].toLowerCase(Locale.ROOT);
        int amount = number(args[4], Integer.MIN_VALUE);
        if (amount == Integer.MIN_VALUE || (!mode.equals("add") && !mode.equals("set"))) {
            plugin.msg().send(sender, "usage", "usage", "/gens admin slots <add|set> <jugador> <cantidad>");
            return;
        }
        editPlayer(sender, args[3], data -> {
            data.setExtraSlots(mode.equals("add") ? data.extraSlots() + amount : amount);
            plugin.msg().send(sender, "admin-slots", "player", data.name(), "extra", String.valueOf(data.extraSlots()));
        });
    }

    private void event(CommandSender sender, String[] args) {
        String action = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "";
        if (action.equals("stop")) {
            if (!plugin.events().end(true)) {
                plugin.msg().send(sender, "event-none");
            }
            return;
        }
        if (!action.equals("start") || args.length < 4) {
            EventManager.Active active = plugin.events().active();
            if (active != null) {
                plugin.msg().send(sender, "event-status", "event", plugin.events().display(active.type()),
                        "time", Text.time(active.remainingSeconds()));
            }
            plugin.msg().send(sender, "usage", "usage", "/gens admin event <start|stop> [tipo] [segundos]");
            return;
        }
        EventType type = EventType.parse(args[3]);
        if (type == null) {
            plugin.msg().send(sender, "event-unknown", "event", args[3]);
            return;
        }
        long seconds = args.length > 4 ? Durations.seconds(args[4], plugin.events().defaultSeconds(type)) : 0;
        plugin.events().begin(type, seconds, 0);
        plugin.msg().send(sender, "admin-event-started", "event", plugin.events().display(type),
                "time", Text.time(seconds > 0 ? seconds : plugin.events().defaultSeconds(type)));
    }

    // ── tab completion ──

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean admin = sender.hasPermission("radiantgens.admin");
        if (args.length == 1) {
            List<String> options = new ArrayList<>(PLAYER_SUBS);
            if (admin) {
                options.add("admin");
            }
            return filter(options, args[0]);
        }
        if (!admin || !args[0].equalsIgnoreCase("admin")) {
            return List.of();
        }
        if (args.length == 2) {
            return filter(ADMIN_SUBS, args[1]);
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        return switch (sub) {
            case "givegen" -> switch (args.length) {
                case 3 -> players(args[2]);
                case 4 -> filter(plugin.registry().ids(), args[3]);
                case 5 -> filter(List.of("1", "8", "16", "64"), args[4]);
                default -> List.of();
            };
            case "givehoe" -> switch (args.length) {
                case 3 -> players(args[2]);
                case 4 -> filter(List.of("1", "10", "50", String.valueOf(plugin.hoes().maxLevel())), args[3]);
                default -> List.of();
            };
            case "givesellwand" -> switch (args.length) {
                case 3 -> players(args[2]);
                case 4 -> filter(plugin.sellwands().ids(), args[3]);
                case 5 -> filter(List.of("-1", "50", "100", "500"), args[4]);
                default -> List.of();
            };
            case "tokens" -> switch (args.length) {
                case 3 -> filter(List.of("give", "set", "take"), args[2]);
                case 4 -> players(args[3]);
                case 5 -> filter(List.of("100", "1000", "10000"), args[4]);
                case 6 -> filter(List.of("-s"), args[5]);
                default -> List.of();
            };
            case "slots" -> switch (args.length) {
                case 3 -> filter(List.of("add", "set"), args[2]);
                case 4 -> players(args[3]);
                case 5 -> filter(List.of("1", "5", "10"), args[4]);
                default -> List.of();
            };
            case "event" -> switch (args.length) {
                case 3 -> filter(List.of("start", "stop"), args[2]);
                case 4 -> args[2].equalsIgnoreCase("start") ? filter(eventNames(), args[3]) : List.of();
                case 5 -> args[2].equalsIgnoreCase("start") ? filter(List.of("300", "900", "1800", "3600"), args[4]) : List.of();
                default -> List.of();
            };
            default -> List.of();
        };
    }

    private static List<String> eventNames() {
        List<String> out = new ArrayList<>();
        for (EventType type : EventType.values()) {
            out.add(type.name());
        }
        return out;
    }

    private static List<String> players(String prefix) {
        List<String> names = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            names.add(player.getName());
        }
        return filter(names, prefix);
    }

    static List<String> filter(List<String> options, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(lower)) {
                out.add(option);
            }
        }
        return out;
    }
}
