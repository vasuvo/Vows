package dev.vasuvo.vows.managers;

import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.plugin.Plugin;

/**
 * Grants active Vow of Conflict players bonus maximum health via a keyed MAX_HEALTH attribute
 * modifier. The bonus (in hearts, configurable via {@code conflict-bonus-hearts}) is the
 * non-PvP incentive to take the vow — at the risk of being found and attacked while enjoying it.
 *
 * <p>The modifier is <em>transient</em> (not written to player data): the bonus is always
 * re-derived from the persisted vow and re-applied on join, and staying transient means an
 * uninstall or disable leaves no permanent bonus health behind. Both operations are idempotent:
 * {@link #apply} replaces any existing modifier under our key, and {@link #remove} is a no-op if
 * none is present.
 */
public class HealthBonusManager {

    private static final double HEALTH_PER_HEART = 2.0;

    private final Plugin plugin;
    private final NamespacedKey modifierKey;

    public HealthBonusManager(Plugin plugin) {
        this.plugin = plugin;
        this.modifierKey = new NamespacedKey(plugin, "conflict_health_bonus");
    }

    public void apply(Player player) {
        AttributeInstance attribute = player.getAttribute(Attribute.MAX_HEALTH);
        if (attribute == null) {
            return;
        }
        // Always clear first so a config change to the heart count takes effect on re-apply.
        attribute.removeModifier(modifierKey);

        double bonusHearts = plugin.getConfig().getDouble("conflict-bonus-hearts", 5.0);
        if (bonusHearts <= 0) {
            return;
        }
        attribute.addTransientModifier(new AttributeModifier(
                modifierKey,
                bonusHearts * HEALTH_PER_HEART,
                AttributeModifier.Operation.ADD_NUMBER,
                EquipmentSlotGroup.ANY));
    }

    /** Removes the bonus. Current health above the new maximum is clamped by the server. */
    public void remove(Player player) {
        AttributeInstance attribute = player.getAttribute(Attribute.MAX_HEALTH);
        if (attribute != null) {
            attribute.removeModifier(modifierKey);
        }
    }
}
