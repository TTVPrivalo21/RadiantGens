package dev.privalo.gens.util;

import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;

import java.util.Locale;

/** Sounds written as "key:volume:pitch" in the YAML files ("entity.player.levelup:1:1.2"). */
public final class Fx {

    private Fx() {
        throw new AssertionError("Clase de utilidades: no se instancia");
    }

    public static void sound(Player player, String spec) {
        if (player == null || spec == null || spec.isBlank()) {
            return;
        }
        play(player, player.getLocation(), spec);
    }

    public static void sound(Player player, Location at, String spec) {
        if (player == null || at == null || spec == null || spec.isBlank()) {
            return;
        }
        play(player, at, spec);
    }

    private static void play(Player player, Location at, String spec) {
        String[] parts = spec.trim().split(":");
        int offset = parts.length > 1 && parts[0].equalsIgnoreCase("minecraft") ? 1 : 0;
        String key = parts[offset].toLowerCase(Locale.ROOT);
        float volume = parse(parts, offset + 1, 1f);
        float pitch = parse(parts, offset + 2, 1f);
        player.playSound(at, key, SoundCategory.MASTER, volume, pitch);
    }

    private static float parse(String[] parts, int index, float fallback) {
        if (index >= parts.length) {
            return fallback;
        }
        try {
            return Float.parseFloat(parts[index]);
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}
