package dev.vasuvo.vows;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.plugin.Plugin;

/**
 * Builds player-facing components from the configurable templates under {@code messages.*}
 * in config.yml. Placeholders ({@code <player>}, {@code <seconds>}, {@code <time>}) are
 * replaced with simple string substitution.
 */
public final class Messages {

    private final Plugin plugin;

    public Messages(Plugin plugin) {
        this.plugin = plugin;
    }

    /**
     * @param placeholderPairs alternating placeholder/value pairs, e.g.
     *                         {@code "<player>", name, "<seconds>", "10"}
     */
    public Component get(String key, NamedTextColor color, String... placeholderPairs) {
        String raw = plugin.getConfig().getString("messages." + key, key);
        for (int i = 0; i + 1 < placeholderPairs.length; i += 2) {
            raw = raw.replace(placeholderPairs[i], placeholderPairs[i + 1]);
        }
        return Component.text(raw, color);
    }

    /** Formats a duration as {@code Xm Ys} (or {@code Ys} under a minute), rounding up. */
    public static String formatDuration(long millis) {
        long totalSeconds = (millis + 999) / 1000;
        long minutes = totalSeconds / 60;
        long seconds = totalSeconds % 60;
        return minutes > 0 ? minutes + "m " + seconds + "s" : seconds + "s";
    }

    /** Whole seconds remaining, rounding up. */
    public static long ceilSeconds(long millis) {
        return (millis + 999) / 1000;
    }
}
