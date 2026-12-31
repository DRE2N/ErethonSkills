package de.erethon.spellbook.spells.mob;

import de.erethon.spellbook.api.SpellData;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.util.Vector;

import java.util.Comparator;

/**
 * Closes the wounds of whoever needs it most on its own side.
 *
 * <p>{@code share} of their health comes back if they have less than {@code below} left. {@code beam} are the particles
 * between the hand and them, {@code hitParticles} and {@code hitSounds} appear at them.
 */
public class MendAlly extends MobSpell {

    public MendAlly(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
    }

    @Override
    protected boolean onPrecast() {
        double below = data.getDouble("below", 0.65);
        target = caster.getLocation().getNearbyLivingEntities(range).stream()
                .filter(entity -> entity != caster && !entity.isDead() && isAlly(entity) && health(entity) < below && caster.hasLineOfSight(entity))
                .min(Comparator.comparingDouble(MendAlly::health)).orElse(null);
        return super.onPrecast() && target != null;
    }

    private static double health(LivingEntity entity) {
        return entity.getHealth() / entity.getAttribute(Attribute.MAX_HEALTH).getValue();
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (!target.isValid() || target.getWorld() != caster.getWorld()) {
            endSpell();
            return;
        }
        if (caster instanceof Mob mob) mob.lookAt(target);
        if (currentTicks != castTicks) return;
        Location from = hand(), to = middle(target);
        Vector way = to.toVector().subtract(from.toVector());
        int steps = Math.max(1, (int) Math.ceil(way.length() * 2));
        for (int i = 0; i <= steps; i++) burst(from.clone().add(way.clone().multiply((double) i / steps)), 0.1, 0.05, data.getStringList("beam"));
        burst(to, 1, 0.8, data.getStringList("hitParticles"));
        playAt(to, data.getStringList("hitSounds"));
        target.heal(target.getAttribute(Attribute.MAX_HEALTH).getValue() * data.getDouble("share", 0.2));
    }
}
