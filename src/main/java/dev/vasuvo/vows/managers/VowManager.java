package dev.vasuvo.vows.managers;

import dev.vasuvo.vows.Messages;
import dev.vasuvo.vows.Vow;
import dev.vasuvo.vows.VowsPlugin;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

/**
 * Per-player vow state: swearing logic (grace period, peace cooldown, combat-tag gating),
 * the {@link #canDamage} rule used by all PvP interception, and PDC persistence.
 *
 * <p>State lives in an in-memory map keyed by UUID, loaded from the player's
 * PersistentDataContainer on join and written back on every change (players are necessarily
 * online when their state changes).
 */
public class VowManager {

    private static final class PlayerVowState {
        Vow vow = Vow.PEACE;
        long conflictActiveSince = 0L;
        BukkitTask pendingConflictTask = null;
        long graceEndsAt = 0L;
    }

    private final VowsPlugin plugin;
    private final CombatTagManager combatTags;
    private final NameColorManager nameColors;
    private final HealthBonusManager healthBonus;
    private final Messages messages;
    private final NamespacedKey vowKey;
    private final NamespacedKey conflictSinceKey;
    private final Map<UUID, PlayerVowState> states = new HashMap<>();

    public VowManager(VowsPlugin plugin, CombatTagManager combatTags,
                      NameColorManager nameColors, HealthBonusManager healthBonus,
                      Messages messages) {
        this.plugin = plugin;
        this.combatTags = combatTags;
        this.nameColors = nameColors;
        this.healthBonus = healthBonus;
        this.messages = messages;
        this.vowKey = new NamespacedKey(plugin, "vow");
        this.conflictSinceKey = new NamespacedKey(plugin, "conflict_since");
    }

    // --- Damage rule ------------------------------------------------------------------

    /**
     * True only if both players are under an active (not in-grace) Vow of Conflict.
     * Self-damage is always allowed so ender pearls, own arrows, etc. behave normally.
     */
    public boolean canDamage(Player attacker, Player victim) {
        if (attacker.equals(victim)) {
            return true;
        }
        return getVow(attacker) == Vow.CONFLICT && getVow(victim) == Vow.CONFLICT;
    }

    // --- Swearing ---------------------------------------------------------------------

    public void swearConflict(Player player) {
        PlayerVowState state = state(player);
        if (state.pendingConflictTask != null) {
            player.sendMessage(messages.get("pending-conflict", NamedTextColor.RED));
            return;
        }
        if (state.vow == Vow.CONFLICT) {
            player.sendMessage(messages.get("already-sworn", NamedTextColor.RED));
            return;
        }

        int graceSeconds = plugin.getConfig().getInt("grace-period-seconds", 10);
        plugin.getServer().broadcast(messages.get("conflict-announced", NamedTextColor.RED,
                "<player>", player.getName(),
                "<seconds>", String.valueOf(graceSeconds)));

        UUID playerId = player.getUniqueId();
        state.graceEndsAt = System.currentTimeMillis() + graceSeconds * 1000L;
        state.pendingConflictTask = Bukkit.getScheduler().runTaskLater(plugin,
                () -> activateConflict(playerId), graceSeconds * 20L);
    }

    private void activateConflict(UUID playerId) {
        PlayerVowState state = states.get(playerId);
        Player player = plugin.getServer().getPlayer(playerId);
        if (state == null || player == null || !player.isOnline()) {
            return; // quit during grace cancels the task, but re-check defensively
        }
        state.pendingConflictTask = null;
        state.graceEndsAt = 0L;
        state.vow = Vow.CONFLICT;
        state.conflictActiveSince = System.currentTimeMillis();
        persist(player, state);
        nameColors.apply(player);
        healthBonus.apply(player);
        player.sendMessage(messages.get("conflict-active", NamedTextColor.GOLD));
    }

    public void swearPeace(Player player) {
        PlayerVowState state = state(player);
        if (state.pendingConflictTask != null) {
            // Grace is not cancellable — the pending conflict switch must land first.
            player.sendMessage(messages.get("pending-conflict", NamedTextColor.RED));
            return;
        }
        if (state.vow == Vow.PEACE) {
            player.sendMessage(messages.get("already-sworn", NamedTextColor.RED));
            return;
        }

        long cooldownRemaining = peaceCooldownRemainingMillis(player);
        if (cooldownRemaining > 0) {
            player.sendMessage(messages.get("peace-blocked-cooldown", NamedTextColor.RED,
                    "<time>", Messages.formatDuration(cooldownRemaining)));
            return;
        }

        long tagRemaining = combatTags.remainingMillis(player.getUniqueId());
        if (tagRemaining > 0) {
            player.sendMessage(messages.get("peace-blocked-combat", NamedTextColor.RED,
                    "<seconds>", String.valueOf(Messages.ceilSeconds(tagRemaining))));
            return;
        }

        state.vow = Vow.PEACE;
        state.conflictActiveSince = 0L;
        persist(player, state);
        nameColors.remove(player);
        healthBonus.remove(player);
        plugin.getServer().broadcast(messages.get("peace-announced", NamedTextColor.GOLD,
                "<player>", player.getName()));
    }

    /** Admin force-switch: skips grace, cooldown, and combat tag. */
    public void forceSet(Player target, Vow vow) {
        PlayerVowState state = state(target);
        if (state.pendingConflictTask != null) {
            state.pendingConflictTask.cancel();
            state.pendingConflictTask = null;
            state.graceEndsAt = 0L;
        }
        if (vow == Vow.CONFLICT) {
            state.vow = Vow.CONFLICT;
            // Set to now so the peace cooldown still applies normally from this point.
            state.conflictActiveSince = System.currentTimeMillis();
            persist(target, state);
            nameColors.apply(target);
            healthBonus.apply(target);
            plugin.getServer().broadcast(messages.get("conflict-announced-instant", NamedTextColor.RED,
                    "<player>", target.getName()));
            target.sendMessage(messages.get("conflict-active", NamedTextColor.GOLD));
        } else {
            state.vow = Vow.PEACE;
            state.conflictActiveSince = 0L;
            combatTags.clear(target.getUniqueId());
            persist(target, state);
            nameColors.remove(target);
            healthBonus.remove(target);
            plugin.getServer().broadcast(messages.get("peace-announced", NamedTextColor.GOLD,
                    "<player>", target.getName()));
        }
    }

    // --- Status accessors ---------------------------------------------------------------

    /** The player's effective vow — still PEACE while a conflict switch is in grace. */
    public Vow getVow(Player player) {
        return state(player).vow;
    }

    public boolean isInGrace(Player player) {
        return state(player).pendingConflictTask != null;
    }

    public long graceRemainingMillis(Player player) {
        PlayerVowState state = state(player);
        return state.pendingConflictTask == null
                ? 0
                : Math.max(0, state.graceEndsAt - System.currentTimeMillis());
    }

    /** Milliseconds until the player may return to peace, or 0 if unrestricted by the cooldown. */
    public long peaceCooldownRemainingMillis(Player player) {
        PlayerVowState state = state(player);
        if (state.vow != Vow.CONFLICT) {
            return 0;
        }
        long cooldown = plugin.getConfig().getInt("peace-cooldown-minutes", 30) * 60_000L;
        return Math.max(0, state.conflictActiveSince + cooldown - System.currentTimeMillis());
    }

    // --- Lifecycle ------------------------------------------------------------------------

    public void handleJoin(Player player) {
        PlayerVowState state = load(player);
        states.put(player.getUniqueId(), state);
        // Re-apply/remove name color and health bonus to match the loaded vow. The health
        // modifier in particular does not survive relog/restart, so this restores it.
        if (state.vow == Vow.CONFLICT) {
            nameColors.apply(player);
            healthBonus.apply(player);
        } else {
            nameColors.remove(player);
            healthBonus.remove(player);
        }
    }

    /**
     * Restores the health bonus after a respawn. Respawning copies only base attribute values
     * onto the new player, so the transient modifier is lost on every death. It is re-applied
     * one tick later, once the respawn (and any other plugin's respawn handling) has finished.
     */
    public void handleRespawn(Player player) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && state(player).vow == Vow.CONFLICT) {
                healthBonus.apply(player);
            }
        });
    }

    public void handleQuit(Player player) {
        PlayerVowState state = states.remove(player.getUniqueId());
        if (state != null && state.pendingConflictTask != null) {
            // Design: logging out during grace cancels the pending switch; nothing was
            // persisted yet, so the player simply stays PEACE.
            state.pendingConflictTask.cancel();
        }
        // Combat tags live in their own map and deliberately survive relogs.
    }

    /** Cancels all pending grace tasks (plugin disable). */
    public void shutdown() {
        for (PlayerVowState state : states.values()) {
            if (state.pendingConflictTask != null) {
                state.pendingConflictTask.cancel();
                state.pendingConflictTask = null;
            }
        }
        states.clear();
    }

    // --- Persistence -------------------------------------------------------------------

    private PlayerVowState state(Player player) {
        return states.computeIfAbsent(player.getUniqueId(), id -> load(player));
    }

    private PlayerVowState load(Player player) {
        PlayerVowState state = new PlayerVowState();
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        String stored = pdc.get(vowKey, PersistentDataType.STRING);
        if (stored != null) {
            try {
                state.vow = Vow.valueOf(stored);
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Ignoring unknown stored vow '" + stored
                        + "' for " + player.getName() + "; defaulting to PEACE.");
            }
        }
        state.conflictActiveSince = pdc.getOrDefault(conflictSinceKey, PersistentDataType.LONG, 0L);
        return state;
    }

    private void persist(Player player, PlayerVowState state) {
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        pdc.set(vowKey, PersistentDataType.STRING, state.vow.name());
        pdc.set(conflictSinceKey, PersistentDataType.LONG, state.conflictActiveSince);
    }
}
