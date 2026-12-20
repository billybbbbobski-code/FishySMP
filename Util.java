package dev.fishysmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

public final class Util {
    public static String prefix = "&b&lFishy &8» &7";
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();
    private static final String[] SUFFIX = {"", "K", "M", "B", "T"};

    private Util() {}

    public static Component c(String s) {
        return LEGACY.deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    public static void msg(CommandSender to, String s) {
        to.sendMessage(LEGACY.deserialize(prefix + s));
    }

    public static double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    /** $1.5K, $2M ... */
    public static String money(double v) {
        int i = 0;
        double d = v;
        while (Math.abs(d) >= 1000 && i < SUFFIX.length - 1) {
            d /= 1000;
            i++;
        }
        String s = String.format(Locale.US, "%.2f", d);
        if (s.indexOf('.') >= 0) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return "$" + s + SUFFIX[i];
    }

    public static String full(double v) {
        return "$" + new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.US)).format(v);
    }

    /** Parses 1500, 1.5k, 2m, 3b, 1t */
    public static double parseAmount(String in) {
        String s = in.toLowerCase(Locale.ROOT).replace(",", "").replace("$", "").trim();
        double mult = 1;
        if (!s.isEmpty()) {
            switch (s.charAt(s.length() - 1)) {
                case 'k' -> mult = 1e3;
                case 'm' -> mult = 1e6;
                case 'b' -> mult = 1e9;
                case 't' -> mult = 1e12;
                default -> { }
            }
            if (mult != 1) s = s.substring(0, s.length() - 1);
        }
        double v = Double.parseDouble(s) * mult;
        if (Double.isNaN(v) || Double.isInfinite(v)) throw new NumberFormatException();
        return round(v);
    }

    public static String duration(long sec) {
        if (sec < 0) sec = 0;
        long d = sec / 86400, h = (sec % 86400) / 3600, m = (sec % 3600) / 60, s = sec % 60;
        if (d > 0) return d + "d " + h + "h";
        if (h > 0) return h + "h " + m + "m";
        if (m > 0) return m + "m " + s + "s";
        return s + "s";
    }

    public static String pretty(Material m) {
        return Arrays.stream(m.name().toLowerCase(Locale.ROOT).split("_"))
                .map(w -> Character.toUpperCase(w.charAt(0)) + w.substring(1))
                .collect(Collectors.joining(" "));
    }

    public static ItemStack icon(Material m, String name, String... lore) {
        ItemStack item = new ItemStack(m);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(c(name));
        if (lore.length > 0) meta.lore(Arrays.stream(lore).map(Util::c).toList());
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }
}
