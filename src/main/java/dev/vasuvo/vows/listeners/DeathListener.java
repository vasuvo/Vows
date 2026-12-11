package dev.vasuvo.vows.listeners;

import dev.vasuvo.vows.managers.CombatTagManager;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;

/**
 * The keepInventory override. The server runs {@code keepInventory=true}, so on a PvP-attributed
 * death ({@link Player#getKiller()} — the same attribution vanilla uses for "slain by" messages)
 * vanilla drop behavior is reconstructed manually: full inventory drops, XP drops and resets.
 * Every other death keeps inventory and XP as normal.
 *
 * <p>No vow check is needed: a player-attributed kill implies PvP damage was allowed, which
 * already implies both were active CONFLICT (admin force-switch mid-fight is an accepted edge).
 */
public class DeathListener implements Listener {

    private final CombatTagManager combatTags;

    public DeathListener(CombatTagManager combatTags) {
        this.combatTags = combatTags;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller(); // vanilla kill attribution (melee + projectiles)
        if (killer == null || killer.equals(victim)) {
            return;
        }
        if (!event.getKeepInventory()) {
            return; // gamerule already off; vanilla handles the drops
        }

        event.setKeepInventory(false);
        event.getDrops().clear();
        for (ItemStack item : victim.getInventory().getContents()) {
            if (item == null || item.getType().isAir()) {
                continue;
            }
            if (item.containsEnchantment(Enchantment.VANISHING_CURSE)) {
                continue; // honor Curse of Vanishing, which raw-inventory iteration would bypass
            }
            event.getDrops().add(item);
        }
        event.setKeepLevel(false);
        event.setNewLevel(0);
        event.setNewExp(0);
        event.setDroppedExp(Math.min(victim.getLevel() * 7, 100)); // vanilla player XP-drop formula
    }

    /** Death clears the combat tag regardless of cause. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeathMonitor(PlayerDeathEvent event) {
        combatTags.clear(event.getEntity().getUniqueId());
    }
}
