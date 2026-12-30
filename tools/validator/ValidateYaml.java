import dev.privalo.gens.util.Durations;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Offline validation of RadiantGens' shipped YAML (no server needed): syntax, required keys, durations,
 * enums, materials, the 28 generator tiers and their drops, hoe enchants, crops, token shop rewards,
 * sellwands.yml, sounds, MiniMessage in every text and that every key literal used in the code exists.
 *
 * Usage: java ValidateYaml &lt;resources-dir&gt; &lt;comma-separated-literals-from-code&gt;
 */
public final class ValidateYaml {

    private static final List<String> errors = new ArrayList<>();
    private static final List<String> warnings = new ArrayList<>();
    private static final MiniMessage MM = MiniMessage.miniMessage();
    /** Literals that are storage field names (YAML backend) rather than configuration keys. */
    private static final Set<String> CODE_ONLY_LITERALS = Set.of("extra-slots", "highest-tier", "total-sold", "placed-at",
            "starter-given");
    private static final Set<String> EVENTS = Set.of("SELL_MULTIPLIER", "GENERATOR_UPGRADE", "GENERATOR_SPEED",
            "DROP_MULTIPLIER", "MIXED_UP");
    private static final List<String> ENCHANTS = List.of("harvest_boost", "token_finder", "key_finder", "area_harvester",
            "haste", "speed", "auto_sell");
    private static final List<String> TITLES = List.of("main", "shop", "upgrade", "my-gens", "sellwands", "settings", "hoe",
            "token-shop", "top", "admin", "admin-catalog", "admin-players", "admin-player", "admin-events", "admin-gens",
            "player-picker", "generator", "confirm");
    private static final List<String> MODES = List.of("AUTO", "STORAGE", "GROUND");
    private static final List<String> FILTERS = List.of("all", "active", "corrupted", "stored");
    private static final List<String> SETTINGS = List.of("auto-sell", "corruption-alerts", "event-alerts", "event-bossbar",
            "sounds", "harvest-actionbar", "sell-summary");

    public static void main(String[] args) {
        File dir = new File(args[0]);
        String[] literals = args.length > 1 && !args[1].isBlank() ? args[1].split(",") : new String[0];

        YamlConfiguration config = load(dir, "config.yml");
        YamlConfiguration gens = load(dir, "gens.yml");
        YamlConfiguration hoes = load(dir, "hoes.yml");
        YamlConfiguration worth = load(dir, "worth.yml");
        YamlConfiguration gui = load(dir, "gui.yml");
        YamlConfiguration plugin = load(dir, "plugin.yml");
        YamlConfiguration sellwands = load(dir, "sellwands.yml");
        if (!errors.isEmpty()) {
            finish();
            return;
        }

        // plugin.yml
        require(plugin, "plugin.yml", "name", "version", "main", "api-version");
        for (String command : List.of("gens", "hoe", "sell")) {
            if (!plugin.isConfigurationSection("commands." + command)) {
                errors.add("plugin.yml: falta el comando '" + command + "'");
            }
        }
        if (!plugin.isConfigurationSection("permissions.radiantgens.admin")) {
            errors.add("plugin.yml: falta el permiso radiantgens.admin");
        }

        Set<String> tierIds = validateGens(gens);
        validateConfig(config, tierIds);
        Set<String> wandIds = validateSellwands(sellwands);
        validateHoes(hoes, tierIds, wandIds);
        validateWorth(worth);
        validateGui(gui);
        for (YamlConfiguration yaml : List.of(config, gens, hoes, gui, sellwands)) {
            texts(yaml, yaml == config ? "config.yml" : yaml == gens ? "gens.yml" : yaml == hoes ? "hoes.yml"
                    : yaml == gui ? "gui.yml" : "sellwands.yml");
        }

        // literals used in the code must exist somewhere in the YAML (message keys, config keys, buttons)
        Set<String> knownKeys = new HashSet<>();
        for (YamlConfiguration yaml : List.of(config, gens, hoes, worth, gui, sellwands)) {
            for (String path : yaml.getKeys(true)) {
                for (String part : path.split("\\.")) {
                    knownKeys.add(part);
                }
            }
        }
        int checked = 0;
        for (String literal : literals) {
            String key = literal.trim();
            if (key.isEmpty() || CODE_ONLY_LITERALS.contains(key)) {
                continue;
            }
            checked++;
            if (!knownKeys.contains(key)) {
                errors.add("código: la clave '" + key + "' no existe en ningún .yml");
            }
        }
        System.out.println("Literales del código comprobados: " + checked);
        finish();
    }

    // ── gens.yml ──

    private static Set<String> validateGens(YamlConfiguration gens) {
        Set<String> ids = new TreeSet<>();
        require(gens, "gens.yml", "generator-item.name", "generator-item.lore", "generator-item.drop-line", "drop-item.value-line");
        ConfigurationSection tiers = gens.getConfigurationSection("tiers");
        if (tiers == null) {
            errors.add("gens.yml: falta la sección tiers");
            return ids;
        }
        Set<Integer> numbers = new TreeSet<>();
        for (String id : tiers.getKeys(false)) {
            String where = "gens.yml tiers." + id;
            ConfigurationSection t = tiers.getConfigurationSection(id);
            if (t == null) {
                errors.add(where + ": debe ser una sección");
                continue;
            }
            if (!id.matches("[a-z0-9_]+")) {
                errors.add(where + ": el id debe ser minúsculas/números/_");
            }
            ids.add(id);
            int number = t.getInt("tier", -1);
            if (number <= 0 || !numbers.add(number)) {
                errors.add(where + ".tier: número inválido o repetido (" + number + ")");
            }
            material(where + ".block", t.getString("block"));
            if (t.getDouble("interval", 0) < 0.25) {
                errors.add(where + ".interval: debe ser ≥ 0.25 segundos");
            }
            if (t.getDouble("price", -1) < 0 || t.getDouble("upgrade-cost", -1) < 0) {
                errors.add(where + ": price y upgrade-cost deben ser ≥ 0");
            }
            ConfigurationSection drops = t.getConfigurationSection("drops");
            if (drops == null || drops.getKeys(false).isEmpty()) {
                errors.add(where + ": sin drops");
                continue;
            }
            boolean hasItem = false;
            for (String dropId : drops.getKeys(false)) {
                ConfigurationSection d = drops.getConfigurationSection(dropId);
                String dw = where + ".drops." + dropId;
                if (d == null) {
                    errors.add(dw + ": debe ser una sección");
                    continue;
                }
                if (d.getDouble("weight", 1) <= 0) {
                    errors.add(dw + ".weight: debe ser > 0");
                }
                boolean item = d.contains("material");
                if (item) {
                    material(dw + ".material", d.getString("material"));
                    hasItem = true;
                    if (!d.getString("amount", "1").matches("\\d+(-\\d+)?")) {
                        errors.add(dw + ".amount: debe ser N o MIN-MAX");
                    }
                    if (d.getDouble("value", -1) < 0) {
                        errors.add(dw + ".value: debe ser ≥ 0");
                    }
                }
                if (!item && d.getStringList("commands").isEmpty()) {
                    errors.add(dw + ": necesita material, commands o ambos");
                }
            }
            if (!hasItem) {
                warnings.add(where + ": solo tiene drops de comando");
            }
        }
        if (ids.size() != 28) {
            errors.add("gens.yml: se esperaban 28 tiers preconfigurados y hay " + ids.size());
        }
        int expected = 1;
        for (int number : numbers) {
            if (number != expected++) {
                errors.add("gens.yml: los números de tier deben ser consecutivos desde 1 (falta " + (expected - 1) + ")");
                break;
            }
        }
        return ids;
    }

    // ── config.yml ──

    private static void validateConfig(YamlConfiguration config, Set<String> tierIds) {
        oneOf(config, "config.yml", "storage.type", "sqlite", "yaml");
        oneOf(config, "config.yml", "update-checker.source", "github", "spigot");
        oneOf(config, "config.yml", "generators.delivery.mode", "DROP", "VIRTUAL");
        duration(config, "config.yml", "storage.autosave", "auto-sell.summary-interval", "events.auto.interval");
        if (!config.getString("update-checker.github-repo", "").equals("TTVPrivalo21/RadiantGens")) {
            errors.add("config.yml: update-checker.github-repo debe ser TTVPrivalo21/RadiantGens");
        }
        if (!config.isInt("update-checker.spigot-resource-id")) {
            errors.add("config.yml: update-checker.spigot-resource-id debe ser un número entero");
        }
        if (!config.getString("update-checker.spigot-author-url", "").matches("https://www\\.spigotmc\\.org/resources/authors/[^/]*\\.\\d+/?")) {
            errors.add("config.yml: update-checker.spigot-author-url no tiene el formato .../authors/nombre.ID/");
        }
        if (!config.isBoolean("update-checker.notify-admins-on-join")) {
            errors.add("config.yml: update-checker.notify-admins-on-join debe ser true/false");
        }
        double chance = config.getDouble("corruption.chance", -1);
        if (chance < 0 || chance > 1) {
            errors.add("config.yml: corruption.chance debe estar entre 0 y 1");
        }
        if (!config.getString("corruption.particle", "").matches("[A-Z_]*")) {
            errors.add("config.yml: corruption.particle debe ser un Particle en mayúsculas");
        }
        for (String entry : config.getStringList("on-join-generators.items")) {
            String tier = entry.split(":")[0].trim().toLowerCase(Locale.ROOT);
            if (!tierIds.contains(tier) && !tier.matches("\\d+")) {
                errors.add("config.yml on-join-generators: tier desconocido '" + tier + "'");
            }
        }
        ConfigurationSection perms = config.getConfigurationSection("multipliers.permissions");
        if (perms != null) {
            for (String rank : perms.getKeys(false)) {
                if (!perms.isDouble(rank) && !perms.isInt(rank)) {
                    errors.add("config.yml multipliers.permissions." + rank + ": debe ser un número");
                }
            }
        }
        for (String mode : config.getStringList("generators.delivery.allowed-modes")) {
            if (!MODES.contains(mode.toUpperCase(Locale.ROOT))) {
                errors.add("config.yml generators.delivery.allowed-modes: modo desconocido '" + mode + "' (AUTO, STORAGE, GROUND)");
            }
        }
        oneOf(config, "config.yml", "generators.interact.sneak-action", "MENU", "UPGRADE", "LEVEL", "COLLECT", "NONE");
        if (config.getInt("generators.levels.max", 0) < 0) {
            errors.add("config.yml generators.levels.max: debe ser ≥ 0");
        }
        for (String key : List.of("speed-per-level", "cost-multiplier")) {
            if (config.getDouble("generators.levels." + key, -1) < 0) {
                errors.add("config.yml generators.levels." + key + ": debe ser ≥ 0");
            }
        }
        if (config.getDouble("generators.levels.cost-growth", 0) < 1) {
            errors.add("config.yml generators.levels.cost-growth: debe ser ≥ 1");
        }
        for (String key : List.of("money-threshold", "token-threshold")) {
            if (config.getDouble("confirmations." + key, -1) < 0) {
                errors.add("config.yml confirmations." + key + ": debe ser ≥ 0 (0 = sin confirmación)");
            }
        }
        if (config.getDouble("multipliers.prestige-bonus", -1) < 0) {
            errors.add("config.yml multipliers.prestige-bonus: debe ser ≥ 0");
        }
        for (String text : config.getStringList("events.admin-durations")) {
            if (!dev.privalo.gens.util.Durations.valid(text)) {
                errors.add("config.yml events.admin-durations: duración inválida '" + text + "'");
            }
        }
        for (Object value : config.getList("events.admin-multipliers", List.of())) {
            if (!(value instanceof Number number) || number.doubleValue() <= 0) {
                errors.add("config.yml events.admin-multipliers: '" + value + "' debe ser un número > 0");
            }
        }
        ConfigurationSection types = config.getConfigurationSection("events.types");
        for (String type : EVENTS) {
            if (types == null || !types.isConfigurationSection(type)) {
                errors.add("config.yml: falta events.types." + type);
                continue;
            }
            duration(config, "config.yml", "events.types." + type + ".duration");
            material("config.yml events.types." + type + ".icon", types.getString(type + ".icon"));
            oneOf(config, "config.yml", "events.types." + type + ".bossbar-color", "PINK", "BLUE", "RED", "GREEN", "YELLOW", "PURPLE", "WHITE");
        }
        for (String type : config.getStringList("events.auto.types")) {
            if (!EVENTS.contains(type)) {
                errors.add("config.yml events.auto.types: evento desconocido '" + type + "'");
            }
        }
        ConfigurationSection sounds = config.getConfigurationSection("sounds");
        if (sounds != null) {
            for (String key : sounds.getKeys(false)) {
                sound("config.yml sounds." + key, sounds.getString(key));
            }
        }
        sound("config.yml events.start-sound", config.getString("events.start-sound"));
        if (!config.isConfigurationSection("messages")) {
            errors.add("config.yml: falta la sección messages");
        }
        if (config.isConfigurationSection("sellwands")) {
            warnings.add("config.yml: la sección sellwands ya no se usa; las sellwands están en sellwands.yml");
        }
    }

    // ── sellwands.yml ──

    private static Set<String> validateSellwands(YamlConfiguration yaml) {
        material("sellwands.yml item.material", yaml.getString("item.material"));
        if (!"BLAZE_ROD".equals(yaml.getString("item.material"))) {
            warnings.add("sellwands.yml item.material: el diseño de la sellwand es una varita de blaze (BLAZE_ROD)");
        }
        for (String container : yaml.getStringList("use.containers")) {
            if (!container.equals("SHULKER_BOX")) {
                material("sellwands.yml use.containers", container);
            }
        }
        if (yaml.getLong("use.cooldown-ms", -1) < 0) {
            errors.add("sellwands.yml use.cooldown-ms: debe ser ≥ 0");
        }
        double radius = yaml.getDouble("use.nearby.radius", 0);
        if (radius < 1 || radius > 32) {
            errors.add("sellwands.yml use.nearby.radius: entre 1 y 32");
        }
        sound("sellwands.yml feedback.sound", yaml.getString("feedback.sound"));
        sound("sellwands.yml feedback.break-sound", yaml.getString("feedback.break-sound"));
        String particle = yaml.getString("feedback.particle", "");
        if (!particle.isEmpty()) {
            try {
                org.bukkit.Particle.valueOf(particle);
            } catch (IllegalArgumentException ex) {
                errors.add("sellwands.yml feedback.particle: partícula desconocida '" + particle + "'");
            }
        }
        Set<String> wands = new TreeSet<>();
        ConfigurationSection tiers = yaml.getConfigurationSection("tiers");
        if (tiers == null || tiers.getKeys(false).isEmpty()) {
            errors.add("sellwands.yml: no hay tiers");
            return wands;
        }
        for (String id : tiers.getKeys(false)) {
            wands.add(id);
            String where = "sellwands.yml tiers." + id;
            if (!tiers.isString(id + ".name")) {
                errors.add(where + ".name: falta el nombre");
            }
            if (tiers.isSet(id + ".material")) {
                material(where + ".material", tiers.getString(id + ".material"));
            }
            if (tiers.getDouble(id + ".multiplier", 0) <= 0) {
                errors.add(where + ".multiplier: debe ser > 0");
            }
            if (!tiers.isInt(id + ".uses") || tiers.getInt(id + ".uses") == 0 || tiers.getInt(id + ".uses") < -1) {
                errors.add(where + ".uses: entero > 0, o -1 = infinita");
            }
            if (tiers.isSet(id + ".custom-model-data") && !tiers.isInt(id + ".custom-model-data")) {
                errors.add(where + ".custom-model-data: debe ser un entero (0 = ninguno)");
            }
        }
        return wands;
    }

    // ── hoes.yml ──

    private static void validateHoes(YamlConfiguration hoes, Set<String> tierIds, Set<String> wandIds) {
        material("hoes.yml item.material", hoes.getString("item.material"));
        require(hoes, "hoes.yml", "item.name", "item.lore", "leveling.max-level", "leveling.xp-base", "leveling.xp-growth",
                "prestige.max", "harvest.replant");
        if (hoes.getInt("leveling.max-level", 0) <= 0 || hoes.getDouble("leveling.xp-base", 0) <= 0
                || hoes.getDouble("leveling.xp-growth", 0) < 1) {
            errors.add("hoes.yml leveling: max-level > 0, xp-base > 0 y xp-growth ≥ 1");
        }
        sound("hoes.yml harvest.sound", hoes.getString("harvest.sound"));
        ConfigurationSection crops = hoes.getConfigurationSection("crops");
        if (crops == null || crops.getKeys(false).isEmpty()) {
            errors.add("hoes.yml: no hay crops");
        } else {
            for (String crop : crops.getKeys(false)) {
                material("hoes.yml crops." + crop, crop);
                double chance = crops.getDouble(crop + ".token-chance", 0);
                if (chance < 0 || chance > 1) {
                    errors.add("hoes.yml crops." + crop + ".token-chance: entre 0 y 1");
                }
            }
        }
        for (String id : ENCHANTS) {
            ConfigurationSection e = hoes.getConfigurationSection("enchants." + id);
            String where = "hoes.yml enchants." + id;
            if (e == null) {
                errors.add(where + ": falta");
                continue;
            }
            if (e.getInt("max-level", 0) <= 0 || e.getDouble("cost", 0) <= 0 || e.getDouble("cost-growth", 0) < 1) {
                errors.add(where + ": max-level > 0, cost > 0 y cost-growth ≥ 1");
            }
            material(where + ".icon", e.getString("icon"));
        }
        ConfigurationSection items = hoes.getConfigurationSection("token-shop.items");
        if (items == null || items.getKeys(false).isEmpty()) {
            warnings.add("hoes.yml: la tienda de tokens está vacía");
            return;
        }
        for (String id : items.getKeys(false)) {
            String where = "hoes.yml token-shop.items." + id;
            material(where + ".icon", items.getString(id + ".icon"));
            if (items.getLong(id + ".cost", -1) < 0) {
                errors.add(where + ".cost: debe ser ≥ 0");
            }
            for (String reward : items.getStringList(id + ".rewards")) {
                String[] parts = reward.split(":");
                String type = parts[0].toLowerCase(Locale.ROOT);
                switch (type) {
                    case "slots", "multiplier", "money" -> {
                        if (parts.length != 2 || !parts[1].matches("-?\\d+(\\.\\d+)?")) {
                            errors.add(where + ": recompensa '" + reward + "' debe ser " + type + ":número");
                        }
                    }
                    case "sellwand" -> {
                        if (parts.length < 2 || !wandIds.contains(parts[1])) {
                            errors.add(where + ": sellwand desconocida en '" + reward + "'");
                        }
                    }
                    case "generator" -> {
                        if (parts.length < 2 || !tierIds.contains(parts[1])) {
                            errors.add(where + ": tier desconocido en '" + reward + "'");
                        }
                    }
                    case "command" -> {
                        if (parts.length < 2) {
                            errors.add(where + ": comando vacío en '" + reward + "'");
                        }
                    }
                    default -> errors.add(where + ": recompensa desconocida '" + reward + "'");
                }
            }
        }
    }

    // ── worth.yml / gui.yml ──

    private static void validateWorth(YamlConfiguration worth) {
        ConfigurationSection section = worth.getConfigurationSection("worth");
        if (section == null) {
            errors.add("worth.yml: falta la sección worth");
            return;
        }
        for (String key : section.getKeys(false)) {
            material("worth.yml worth." + key, key);
            if (section.getDouble(key, 0) <= 0) {
                errors.add("worth.yml worth." + key + ": el valor debe ser > 0");
            }
        }
    }

    private static void validateGui(YamlConfiguration gui) {
        material("gui.yml filler", gui.getString("filler"));
        material("gui.yml inner-filler", gui.getString("inner-filler"));
        sound("gui.yml click-sound", gui.getString("click-sound"));
        for (String title : TITLES) {
            if (!gui.isString("titles." + title)) {
                errors.add("gui.yml: falta titles." + title);
            }
        }
        for (String mode : MODES) {
            String key = "modes." + mode.toLowerCase(Locale.ROOT);
            if (!gui.isString(key + ".name") || !gui.isString(key + ".description")) {
                errors.add("gui.yml: falta " + key + ".name/.description");
            }
        }
        for (String filter : FILTERS) {
            if (!gui.isString("filters." + filter)) {
                errors.add("gui.yml: falta filters." + filter);
            }
        }
        material("gui.yml generator.command-icon", gui.getString("generator.command-icon"));
        for (String setting : SETTINGS) {
            if (!gui.isConfigurationSection("settings." + setting)) {
                errors.add("gui.yml: falta settings." + setting);
            } else {
                material("gui.yml settings." + setting + ".material", gui.getString("settings." + setting + ".material"));
            }
        }
        ConfigurationSection buttons = gui.getConfigurationSection("buttons");
        if (buttons == null) {
            errors.add("gui.yml: falta la sección buttons");
            return;
        }
        for (String key : buttons.getKeys(false)) {
            material("gui.yml buttons." + key + ".material", buttons.getString(key + ".material"));
        }
    }

    // ── helpers ──

    /** Every string (and string list) containing a tag must be valid MiniMessage. */
    private static void texts(YamlConfiguration yaml, String file) {
        for (String path : yaml.getKeys(true)) {
            if (yaml.isString(path)) {
                miniMessage(file + " " + path, yaml.getString(path));
            } else if (yaml.isList(path)) {
                for (String line : yaml.getStringList(path)) {
                    miniMessage(file + " " + path, line);
                }
            }
        }
    }

    private static YamlConfiguration load(File dir, String name) {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(new File(dir, name));
        } catch (Exception ex) {
            errors.add(name + ": YAML inválido: " + ex.getMessage());
        }
        return yaml;
    }

    private static void require(YamlConfiguration yaml, String file, String... paths) {
        for (String path : paths) {
            if (!yaml.contains(path)) {
                errors.add(file + ": falta '" + path + "'");
            }
        }
    }

    private static void oneOf(YamlConfiguration yaml, String file, String path, String... allowed) {
        String value = yaml.getString(path);
        if (value == null) {
            errors.add(file + ": falta '" + path + "'");
            return;
        }
        for (String option : allowed) {
            if (option.equalsIgnoreCase(value)) {
                return;
            }
        }
        errors.add(file + ": " + path + " = '" + value + "' (válidos: " + String.join(", ", allowed) + ")");
    }

    private static void duration(YamlConfiguration yaml, String file, String... paths) {
        for (String path : paths) {
            String value = yaml.getString(path);
            if (value == null) {
                errors.add(file + ": falta la duración '" + path + "'");
            } else if (!Durations.valid(value)) {
                errors.add(file + ": " + path + " = '" + value + "' no es una duración (15s, 2m, 1h30m)");
            }
        }
    }

    private static void material(String where, String name) {
        if (name == null || name.isBlank()) {
            errors.add(where + ": falta el material");
            return;
        }
        Material material = Material.matchMaterial(name.trim().toUpperCase(Locale.ROOT));
        if (material == null || material.name().endsWith("AIR")) {
            errors.add(where + ": material inválido '" + name + "'");
        }
    }

    private static void miniMessage(String where, String text) {
        if (text == null || !text.contains("<")) {
            return;
        }
        try {
            String probe = text.replaceAll("%[a-z_0-9]+%", "x");
            MM.deserialize(probe);
            int open = probe.length() - probe.replace("<", "").length();
            int close = probe.length() - probe.replace(">", "").length();
            if (open != close) {
                errors.add(where + ": '<' y '>' desequilibrados");
            }
        } catch (RuntimeException ex) {
            errors.add(where + ": MiniMessage inválido: " + ex.getMessage());
        }
    }

    private static void sound(String where, String spec) {
        if (spec == null || spec.isEmpty()) {
            return;
        }
        if (!spec.matches("(minecraft:)?[a-z0-9_.]+(:\\d+(\\.\\d+)?){0,2}")) {
            errors.add(where + ": sonido '" + spec + "' debe ser clave.del.sonido:volumen:tono");
        }
    }

    private static void finish() {
        for (String warning : warnings) {
            System.out.println("AVISO  " + warning);
        }
        for (String error : errors) {
            System.out.println("ERROR  " + error);
        }
        if (!errors.isEmpty()) {
            System.out.println("VALIDACIÓN FALLIDA: " + errors.size() + " error(es)");
            System.exit(1);
        }
        System.out.println("YAML OK: config.yml, gens.yml, hoes.yml, worth.yml, gui.yml, sellwands.yml, plugin.yml");
    }
}
