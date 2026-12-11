package dev.vasuvo.vows.managers;

import java.util.Set;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

/**
 * Colors active Vow of Conflict players' names (above head + tab list) via a scoreboard team
 * on the main scoreboard, so the color is visible to all viewers.
 *
 * <p>Caveat: if another plugin manages scoreboard teams for the same players, the two can
 * conflict — accepted v1 limitation (see README).
 */
public class NameColorManager {

    private static final String TEAM_NAME = "vows_conflict";

    private final Team team;

    public NameColorManager(Plugin plugin) {
        Scoreboard board = plugin.getServer().getScoreboardManager().getMainScoreboard();
        Team existing = board.getTeam(TEAM_NAME);
        this.team = existing != null ? existing : board.registerNewTeam(TEAM_NAME);

        String colorName = plugin.getConfig().getString("conflict-name-color", "red");
        NamedTextColor color = NamedTextColor.NAMES.value(colorName.toLowerCase());
        if (color == null) {
            plugin.getLogger().warning("Unknown conflict-name-color '" + colorName + "', falling back to red.");
            color = NamedTextColor.RED;
        }
        team.color(color);
    }

    /** Idempotent: safe to call for a player already on the team. */
    public void apply(Player player) {
        if (!team.hasEntry(player.getName())) {
            team.addEntry(player.getName());
        }
    }

    /** Idempotent: safe to call for a player not on the team. */
    public void remove(Player player) {
        if (team.hasEntry(player.getName())) {
            team.removeEntry(player.getName());
        }
    }

    /** Clears all entries (used on plugin disable); membership is rebuilt on join. */
    public void clearAll() {
        for (String entry : Set.copyOf(team.getEntries())) {
            team.removeEntry(entry);
        }
    }
}
