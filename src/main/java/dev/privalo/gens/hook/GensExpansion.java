package dev.privalo.gens.hook;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.data.PlayerData;
import dev.privalo.gens.event.EventManager;
import dev.privalo.gens.hoe.HoeData;
import dev.privalo.gens.util.Text;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.Locale;

/**
 * PlaceholderAPI expansion (only loaded when PlaceholderAPI is installed):
 * %radiantgens_placed|slots|slots_free|multiplier|personal_multiplier|event|event_raw|event_time|event_seconds|
 * event_multiplier|tokens|tokens_raw|hoe_level|hoe_prestige|hoe_xp|hoe_progress|hoe_harvested|top_position|corrupted|sold%
 */
public final class GensExpansion extends PlaceholderExpansion {

    private final RadiantGens plugin;

    public GensExpansion(RadiantGens plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "radiantgens";
    }

    @Override
    public String getAuthor() {
        return "Privalo21";
    }

    @Override
    public String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    /** Server-wide placeholders (event), or null for per-player ones. */
    private String global(String key, EventManager.Active event) {
        return switch (key) {
            case "event" -> event == null ? Text.plain(plugin.guiText("summary.no-event")) : Text.plain(plugin.events().display(event.type()));
            case "event_raw" -> event == null ? "" : event.type().name();
            case "event_time" -> event == null ? "-" : Text.time(event.remainingSeconds());
            case "event_seconds" -> event == null ? "0" : String.valueOf(event.remainingSeconds());
            case "event_multiplier" -> event == null ? "1" : Text.number(event.multiplier());
            default -> null;
        };
    }

    @Override
    public String onRequest(OfflinePlayer offline, String params) {
        String key = params.toLowerCase(Locale.ROOT);
        EventManager.Active event = plugin.events().active();
        String global = global(key, event);
        if (global != null) {
            return global;
        }
        if (offline == null) {
            return "";
        }
        if (key.equals("top_position")) {
            int position = plugin.generators().topPosition(offline.getUniqueId());
            return position <= 0 ? "-" : String.valueOf(position);
        }
        if (key.equals("placed")) {
            return String.valueOf(plugin.generators().count(offline.getUniqueId()));
        }
        if (key.equals("corrupted")) {
            return String.valueOf(plugin.generators().corrupted(offline.getUniqueId()));
        }
        if (!(offline.getPlayer() instanceof Player player)) {
            return "";
        }
        PlayerData data = plugin.data().get(player);
        HoeData hoe = plugin.hoes().read(player.getInventory().getItemInMainHand());
        return switch (key) {
            case "slots" -> String.valueOf(plugin.generators().maxSlots(player));
            case "slots_free" -> String.valueOf(Math.max(0, plugin.generators().maxSlots(player) - plugin.generators().count(player.getUniqueId())));
            case "multiplier" -> Text.number(plugin.sell().totalMultiplier(player));
            case "personal_multiplier" -> Text.number(plugin.sell().personalMultiplier(player));
            case "tokens" -> Text.compact(data.tokens());
            case "tokens_raw" -> String.valueOf(data.tokens());
            case "sold" -> Text.compact(data.totalSold());
            case "hoe_level" -> hoe == null ? "-" : String.valueOf(hoe.level());
            case "hoe_prestige" -> hoe == null ? "-" : String.valueOf(hoe.prestige());
            case "hoe_xp" -> hoe == null ? "-" : Text.compact(hoe.xp());
            case "hoe_progress" -> hoe == null ? "-" : plugin.hoes().placeholders("%percent%", hoe);
            case "hoe_harvested" -> hoe == null ? "-" : Text.compact(hoe.harvested());
            default -> null;
        };
    }
}
