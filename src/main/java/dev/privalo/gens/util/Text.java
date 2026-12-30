package dev.privalo.gens.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** MiniMessage helpers and number formatting shared by every RadiantGens text. */
public final class Text {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final String[] SUFFIXES = {"", "K", "M", "B", "T", "Q", "Qi", "Sx", "Sp", "Oc", "No", "Dc"};

    private Text() {
        throw new AssertionError("Clase de utilidades: no se instancia");
    }

    public static Component parse(String text) {
        if (text == null || text.isEmpty()) {
            return Component.empty();
        }
        return MM.deserialize(text);
    }

    /** Parsed text without the italic style Minecraft adds to item names and lore. */
    public static Component item(String text) {
        return parse(text).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static List<Component> items(List<String> lines) {
        List<Component> out = new ArrayList<>(lines.size());
        for (String line : lines) {
            out.add(item(line));
        }
        return out;
    }

    /** Escapes user-provided text (names) before inserting it into a template. */
    public static String escape(String text) {
        return text == null ? "" : MM.escapeTags(text);
    }

    /** Strips every tag: plain text for logs and comparisons. */
    public static String plain(String text) {
        return text == null ? "" : MM.stripTags(text);
    }

    /** Up to two decimals without trailing zeros ("4.5", "12", "1.25"). */
    public static String number(double value) {
        double rounded = Math.round(value * 100.0) / 100.0;
        if (rounded == Math.rint(rounded) && Math.abs(rounded) < 1e15) {
            return String.valueOf((long) rounded);
        }
        String text = String.format(Locale.ROOT, "%.2f", rounded);
        return text.endsWith("0") ? text.substring(0, text.length() - 1) : text;
    }

    /** Compact amounts for money and tokens: 950, 1.2K, 3.45M, 7B ... */
    public static String compact(double value) {
        double abs = Math.abs(value);
        if (abs < 1000) {
            return number(value);
        }
        int index = 0;
        double scaled = value;
        while (Math.abs(scaled) >= 1000 && index < SUFFIXES.length - 1) {
            scaled /= 1000;
            index++;
        }
        return number(scaled) + SUFFIXES[index];
    }

    /** Seconds as "1h 05m" / "1m 05s" / "12s". */
    public static String time(long seconds) {
        long s = Math.max(0, seconds);
        if (s >= 3600) {
            return (s / 3600) + "h " + String.format(Locale.ROOT, "%02dm", (s % 3600) / 60);
        }
        if (s >= 60) {
            return (s / 60) + "m " + String.format(Locale.ROOT, "%02ds", s % 60);
        }
        return s + "s";
    }

    /** A progress bar such as "<#2ECC71>||||||<#3A3A3A>||||" (MiniMessage). */
    public static String bar(double progress, int length, String full, String empty) {
        double clamped = Math.max(0, Math.min(1, progress));
        int filled = (int) Math.round(clamped * length);
        return full + "|".repeat(filled) + empty + "|".repeat(Math.max(0, length - filled));
    }

    /** "DIAMOND_BLOCK" → "Diamond Block". */
    public static String pretty(String enumName) {
        StringBuilder out = new StringBuilder();
        for (String part : enumName.toLowerCase(Locale.ROOT).split("_")) {
            if (part.isEmpty()) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }
}
