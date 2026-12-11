package dev.vasuvo.vows.managers;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * In-memory combat tags. A player is "in combat" for {@code combat-tag-seconds} after last
 * dealing or receiving PvP damage; the tag refreshes on every hit. Tags are deliberately not
 * cleared on quit so relogging doesn't shed the tag within a server session; death clears it.
 */
public class CombatTagManager {

    private final Plugin plugin;
    private final Map<UUID, Long> tagExpiry = new HashMap<>();

    public CombatTagManager(Plugin plugin) {
        this.plugin = plugin;
    }

    public void refresh(Player player) {
        long duration = plugin.getConfig().getInt("combat-tag-seconds", 30) * 1000L;
        tagExpiry.put(player.getUniqueId(), System.currentTimeMillis() + duration);
    }

    /** Milliseconds until the tag expires, or 0 if not tagged. Expired entries are pruned lazily. */
    public long remainingMillis(UUID playerId) {
        Long expiry = tagExpiry.get(playerId);
        if (expiry == null) {
            return 0;
        }
        long remaining = expiry - System.currentTimeMillis();
        if (remaining <= 0) {
            tagExpiry.remove(playerId);
            return 0;
        }
        return remaining;
    }

    public boolean isTagged(UUID playerId) {
        return remainingMillis(playerId) > 0;
    }

    public void clear(UUID playerId) {
        tagExpiry.remove(playerId);
    }
}
