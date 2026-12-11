package dev.vasuvo.vows.listeners;

import dev.vasuvo.vows.Messages;
import dev.vasuvo.vows.Vow;
import dev.vasuvo.vows.managers.CombatTagManager;
import dev.vasuvo.vows.managers.VowManager;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectTypeCategory;
import org.bukkit.potion.PotionType;
import org.jetbrains.annotations.Nullable;

/**
 * All PvP-damage interception: every damage source is resolved to a true attacking player,
 * then gated through one {@link VowManager#canDamage} check. Covers melee, projectiles,
 * harmful splash/lingering potions, and fishing-rod hooks. Indirect/environmental griefing
 * is a stated non-goal (see DESIGN.md), though player-primed TNT is blocked for free.
 */
public class DamageListener implements Listener {

    private static final long NOTICE_INTERVAL_MILLIS = 2000;

    private final VowManager vows;
    private final CombatTagManager combatTags;
    private final Messages messages;
    private final Map<UUID, Long> lastBlockedNotice = new HashMap<>();

    public DamageListener(VowManager vows, CombatTagManager combatTags, Messages messages) {
        this.vows = vows;
        this.combatTags = combatTags;
        this.messages = messages;
    }

    /** Resolves a damager entity to the true attacking player, or null if not player-attributed. */
    @Nullable
    private static Player resolveAttacker(Entity damager) {
        if (damager instanceof Player player) {
            return player;
        }
        if (damager instanceof Projectile projectile
                && projectile.getShooter() instanceof Player shooter) {
            return shooter; // arrows, tridents, snowballs, eggs, crossbow fireworks, thrown potions
        }
        if (damager instanceof TNTPrimed tnt && tnt.getSource() instanceof Player igniter) {
            return igniter;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        Player attacker = resolveAttacker(event.getDamager());
        if (attacker == null || vows.canDamage(attacker, victim)) {
            return;
        }
        event.setCancelled(true);
        sendBlockedNotice(attacker);
    }

    /** Refreshes combat tags for both sides after PvP damage actually lands. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPvpDamageDealt(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        Player attacker = resolveAttacker(event.getDamager());
        if (attacker == null || attacker.equals(victim) || event.getDamage() <= 0) {
            return;
        }
        combatTags.refresh(attacker);
        combatTags.refresh(victim);
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onPotionSplash(PotionSplashEvent event) {
        if (!(event.getPotion().getShooter() instanceof Player attacker)
                || !hasHarmfulEffect(event.getPotion().getEffects())) {
            return;
        }
        boolean blockedAny = false;
        for (LivingEntity affected : event.getAffectedEntities()) {
            if (affected instanceof Player victim && !vows.canDamage(attacker, victim)) {
                event.setIntensity(victim, 0);
                blockedAny = true;
            }
        }
        if (blockedAny) {
            sendBlockedNotice(attacker);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onAreaEffectCloudApply(AreaEffectCloudApplyEvent event) {
        AreaEffectCloud cloud = event.getEntity();
        if (!(cloud.getSource() instanceof Player attacker)
                || !hasHarmfulEffect(cloudEffects(cloud))) {
            return;
        }
        boolean blockedAny = event.getAffectedEntities().removeIf(affected ->
                affected instanceof Player victim && !vows.canDamage(attacker, victim));
        if (blockedAny) {
            sendBlockedNotice(attacker);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onPlayerFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_ENTITY
                || !(event.getCaught() instanceof Player victim)) {
            return;
        }
        Player attacker = event.getPlayer();
        if (vows.canDamage(attacker, victim)) {
            return;
        }
        event.setCancelled(true);
        sendBlockedNotice(attacker);
    }

    private static boolean hasHarmfulEffect(Collection<PotionEffect> effects) {
        for (PotionEffect effect : effects) {
            if (effect.getType().getCategory() == PotionEffectTypeCategory.HARMFUL) {
                return true;
            }
        }
        return false;
    }

    private static List<PotionEffect> cloudEffects(AreaEffectCloud cloud) {
        List<PotionEffect> effects = new ArrayList<>(cloud.getCustomEffects());
        PotionType base = cloud.getBasePotionType();
        if (base != null) {
            effects.addAll(base.getPotionEffects());
        }
        return effects;
    }

    /** Action-bar notice to the attacker, rate-limited to avoid spam during click-spam melee. */
    private void sendBlockedNotice(Player attacker) {
        if (!attacker.isOnline()) {
            return; // e.g. a lingering cloud whose thrower has since logged out
        }
        long now = System.currentTimeMillis();
        Long last = lastBlockedNotice.get(attacker.getUniqueId());
        if (last != null && now - last < NOTICE_INTERVAL_MILLIS) {
            return;
        }
        lastBlockedNotice.put(attacker.getUniqueId(), now);
        String key = vows.getVow(attacker) == Vow.CONFLICT
                ? "attack-blocked-victim-peaceful"
                : "attack-blocked-self-peaceful";
        attacker.sendActionBar(messages.get(key, NamedTextColor.RED));
    }
}
