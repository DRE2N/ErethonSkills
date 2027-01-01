package de.erethon.spellbook.combat;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.function.ToDoubleFunction;

/**
 * What is different when players fight each other: their damage is multiplied with one factor, and who fought a player
 * recently is known to targetless and ally healing.
 */
public final class HealingContext implements Listener {

    private static final NamespacedKey LAST_PLAYER_COMBAT = new NamespacedKey("spellbook", "last_player_combat_at");
    private static final long PLAYER_COMBAT_MILLIS = 10_000L;

    private static double playerDamageMultiplier = 1;
    private static ToDoubleFunction<Player> disciplineMultiplier = player -> 1;

    /** Set from the combat config of Hecate. */
    public static void setPlayerDamageMultiplier(double multiplier) {
        playerDamageMultiplier = multiplier;
    }

    /** On top of the factor between all players: how hard the discipline of this one hits other players. */
    public static void setDisciplineMultiplier(ToDoubleFunction<Player> multiplier) {
        disciplineMultiplier = multiplier;
    }

    /** First of all listeners, so that shields, bonds and bonuses already count with the reduced hit. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void scalePlayerDamage(EntityDamageByEntityEvent event) {
        double factor = playerFactor(event);
        if (factor != 1) event.setDamage(event.getDamage() * factor);
    }

    /** Less healing as well, because it would otherwise outweigh the reduced damage. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void scaleHealing(EntityRegainHealthEvent event) {
        if (event.getEntity() instanceof Player player && isPlayerCombat(player)) {
            event.setAmount(event.getAmount() * playerDamageMultiplier);
        }
    }

    /** @return what the damage of this hit was multiplied with because a player hit another one, otherwise 1 */
    public static double playerFactor(EntityDamageEvent event) {
        Player attacker = hittingPlayer(event);
        return attacker == null ? 1 : playerDamageMultiplier * disciplineMultiplier.applyAsDouble(attacker);
    }

    /** @return the player who lands this hit on another player, or null if it is no such hit */
    public static Player hittingPlayer(EntityDamageEvent event) {
        if (!(event instanceof EntityDamageByEntityEvent hit) || !(hit.getEntity() instanceof Player victim)) return null;
        Player attacker = findPlayer(hit.getDamager());
        // The hit of a mob stays one, even if it answers the skill of a player.
        if (attacker == null && !isLiving(hit.getDamager())) attacker = actingPlayer();
        return attacker == victim ? null : attacker;
    }

    /** For damage that is derived from this hit and dealt with a hit of its own, which is scaled again if it meets a player. */
    public static double withoutPlayerFactor(EntityDamageEvent event, double damage) {
        return damage / playerFactor(event);
    }

    /**
     * A shield takes as much of a hit as it can. It wears off by the whole hit even if another player lands it, because it
     * would otherwise be worth more between players than against mobs.
     *
     * @return what it took, without the factor between players
     */
    public static double absorb(EntityDamageEvent event, double atMost) {
        return absorb(event, atMost, 1);
    }

    /** @return how much of its size a shield is worth against this hit: less if a player hits another one */
    public static double shieldStrength(EntityDamageEvent event, double playerCombatMultiplier) {
        return hittingPlayer(event) == null ? 1 : Math.max(0.01, playerCombatMultiplier);
    }

    /** @param share how much of a hit the shield can take, from 0 to 1 */
    public static double absorb(EntityDamageEvent event, double atMost, double share) {
        double whole = hittingPlayer(event) == null ? event.getDamage() : event.getDamage() / playerDamageMultiplier;
        double taken = Math.clamp(atMost, 0, whole * share);
        if (taken > 0) event.setDamage(event.getDamage() * (1 - taken / whole));
        return taken;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim) || event.getFinalDamage() <= 0) return;
        Player attacker = findPlayer(event.getDamager());
        if (attacker == null || attacker == victim) attacker = actingPlayer();
        if (attacker == null || attacker == victim) return;
        long now = System.currentTimeMillis();
        attacker.getPersistentDataContainer().set(LAST_PLAYER_COMBAT, PersistentDataType.LONG, now);
        victim.getPersistentDataContainer().set(LAST_PLAYER_COMBAT, PersistentDataType.LONG, now);
    }

    public static boolean isPlayerCombat(LivingEntity entity) {
        if (!(entity instanceof Player player)) return false;
        long lastCombat = player.getPersistentDataContainer().getOrDefault(
                LAST_PLAYER_COMBAT, PersistentDataType.LONG, 0L);
        return System.currentTimeMillis() - lastCombat < PLAYER_COMBAT_MILLIS;
    }

    public static boolean isPlayerCombat(LivingEntity caster, LivingEntity healed) {
        return isPlayerCombat(caster) || isPlayerCombat(healed);
    }

    private static Player actingPlayer() {
        CombatSourceContext.Source source = CombatSourceContext.current();
        return source != null && source.actor() instanceof Player player ? player : null;
    }

    private static boolean isLiving(Entity damager) {
        return damager instanceof LivingEntity
                || damager instanceof Projectile projectile && projectile.getShooter() instanceof LivingEntity;
    }

    private static Player findPlayer(Entity damager) {
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player player) return player;
        return null;
    }
}
