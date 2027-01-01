package de.erethon.spellbook.combat;

import de.erethon.papyrus.PDamageType;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The factor between players counts once, also for damage that follows from a hit. */
class PlayerDamageTest {

    private final HealingContext listener = new HealingContext();
    private final Player attacker = entity(Player.class, null);
    private final Player victim = entity(Player.class, null);
    private final Zombie mob = entity(Zombie.class, null);

    @BeforeEach
    void setFactor() {
        HealingContext.setPlayerDamageMultiplier(0.7);
    }

    @AfterEach
    void reset() {
        HealingContext.setPlayerDamageMultiplier(1);
        HealingContext.setDisciplineMultiplier(player -> 1);
    }

    @Test
    void scalesHitsAndShotsOfPlayersOnPlayers() {
        assertEquals(70, hit(attacker, victim).getFinalDamage(), 1e-9);
        assertEquals(70, hit(entity(Projectile.class, attacker), victim).getFinalDamage(), 1e-9);
    }

    @Test
    void leavesMobsAndOwnDamageAlone() {
        assertEquals(100, hit(attacker, mob).getFinalDamage(), 1e-9);
        assertEquals(100, hit(mob, victim).getFinalDamage(), 1e-9);
        assertEquals(100, hit(entity(Projectile.class, mob), victim).getFinalDamage(), 1e-9);
        assertEquals(100, hit(attacker, attacker).getFinalDamage(), 1e-9);
    }

    @Test
    void countsThingsThatActForAPlayerButNotAnsweringMobs() {
        CombatSourceContext.Source source = new CombatSourceContext.Source("spell:test", "Test",
                CombatSourceContext.Kind.SPELL, attacker);
        CombatSourceContext.run(source, () -> {
            assertEquals(70, hit(entity(Entity.class, null), victim).getFinalDamage(), 1e-9);
            assertEquals(100, hit(mob, victim).getFinalDamage(), 1e-9);
        });
    }

    @Test
    void aFollowUpHitIsScaledOnceWhoeverWasHitFirst() {
        EntityDamageByEntityEvent onPlayer = hit(attacker, victim);
        EntityDamageByEntityEvent onMob = hit(attacker, mob);
        for (EntityDamageByEntityEvent first : new EntityDamageByEntityEvent[]{onPlayer, onMob}) {
            double derived = HealingContext.withoutPlayerFactor(first, first.getDamage()) * 0.5;
            assertEquals(35, hit(attacker, victim, derived).getFinalDamage(), 1e-9);
            assertEquals(50, hit(attacker, mob, derived).getFinalDamage(), 1e-9);
        }
    }

    @Test
    void aShieldWearsOffByTheWholeHit() {
        EntityDamageByEntityEvent onPlayer = hit(attacker, victim);
        assertEquals(50, HealingContext.absorb(onPlayer, 50), 1e-9);
        assertEquals(35, onPlayer.getFinalDamage(), 1e-9);
        EntityDamageByEntityEvent ofMob = hit(mob, victim);
        assertEquals(50, HealingContext.absorb(ofMob, 50), 1e-9);
        assertEquals(50, ofMob.getFinalDamage(), 1e-9);
        assertEquals(100, HealingContext.absorb(hit(attacker, victim), 500), 1e-9);
    }

    @Test
    void aDisciplineThatHitsPlayersLessAlsoWearsShieldsLess() {
        HealingContext.setDisciplineMultiplier(player -> player == attacker ? 0.5 : 1);
        EntityDamageByEntityEvent onPlayer = hit(attacker, victim);
        assertEquals(35, onPlayer.getFinalDamage(), 1e-9);
        assertEquals(100, HealingContext.withoutPlayerFactor(onPlayer, 35), 1e-9);
        assertEquals(35, HealingContext.absorb(onPlayer, 500, 0.7), 1e-9);
        assertEquals(10.5, onPlayer.getFinalDamage(), 1e-9);
        assertEquals(100, hit(attacker, mob).getFinalDamage(), 1e-9);
        assertEquals(70, hit(victim, attacker).getFinalDamage(), 1e-9);
    }

    private EntityDamageByEntityEvent hit(Entity damager, LivingEntity target) {
        return hit(damager, target, 100);
    }

    private EntityDamageByEntityEvent hit(Entity damager, LivingEntity target, double damage) {
        EntityDamageByEntityEvent event = new EntityDamageByEntityEvent(damager, target,
                EntityDamageEvent.DamageCause.ENTITY_ATTACK, entity(DamageSource.class, null), damage, (PDamageType) null);
        listener.scalePlayerDamage(event);
        return event;
    }

    private static <T> T entity(Class<T> type, Object shooter) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> switch (method.getName()) {
            case "equals" -> proxy == args[0];
            case "hashCode" -> System.identityHashCode(proxy);
            case "toString" -> type.getSimpleName();
            case "getShooter" -> shooter;
            default -> throw new UnsupportedOperationException(method.getName());
        }));
    }
}
