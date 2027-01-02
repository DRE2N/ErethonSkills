package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import org.bukkit.util.Vector;
import org.bukkit.entity.ItemDisplay;
import de.erethon.papyrus.combat.CombatContext;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.warrior.swordstorm.SwordstormBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;

import java.util.Comparator;

/**
 * Every third hit heals the most hurt ally nearby, and so does the healing of Adrenaline Rush. Without an ally, half of that
 * is lost.
 */
@AllySupport
public class SharedRush extends DisciplineTrait {

    private static final int RISE_TICKS = 11;

    public SharedRush(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    /** @return who gets the healing of a hit */
    public LivingEntity receiver() {
        return allies(caster.getLocation(), data.getDouble("radius", 8)).stream()
                .filter(ally -> ally.getHealth() < ally.getMaxHealth() - 0.5)
                .min(Comparator.comparingDouble(ally -> ally.getHealth() / ally.getMaxHealth()))
                .map(LivingEntity.class::cast).orElse(caster);
    }

    /** The third hit of a row heals an ally. It does nothing for the caster. */
    public void thirdHit() {
        LivingEntity receiver = receiver();
        if (receiver == caster) return;
        double amount = Spellbook.byHealth(caster, data.getDouble("thirdHitHeal", 6), gearShare()) * (HealingContext.isPlayerCombat(caster) ? 0.65 : 1);
        try (CombatContext.Scope ignored = CombatContext.enter(CombatSource.trait(this))) {
            receiver.heal(amount);
        }
        shared(receiver);
        SkillSound.play(receiver, "swordstorm/ready", 0.5f, 1.4f);
    }

    /** What the healing of Adrenaline Rush is multiplied with. */
    public double factor(LivingEntity receiver) {
        if (receiver == caster) return data.getDouble("aloneFactor", 0.5);
        // The rush only counts the health of the level. Allies have more to heal.
        return data.getDouble("allyFactor", 1.3) * Spellbook.byHealth(caster, 100, gearShare()) / Spellbook.byHealth(caster, 100);
    }

    /** How much of the health from gear counts for healing others. */
    private double gearShare() {
        return data.getDouble("gearShare", 0.3);
    }

    public void shared(LivingEntity receiver) {
        SkillModel.flash(look, chest(caster), chest(receiver).toVector(), SwordstormBaseSpell.THEME, "beam_twist", 0.4f, 9);
        if (receiver == caster) return;
        World world = receiver.getWorld();
        // A soft ring goes up along the body.
        float wide = (float) receiver.getWidth() * 2.4f;
        Quaternionf level = SkillVfx.projectileRotation(new Vector(0, 1, 0));
        ItemDisplay ring = keep(SkillModel.spawn(look, receiver.getLocation(), SwordstormBaseSpell.THEME, "ring_0", new Vector3f(wide), level), RISE_TICKS + 1);
        during(ring, RISE_TICKS, () -> receiver.isValid() && receiver.getWorld() == world, age -> {
            float way = age / (float) RISE_TICKS;
            SkillVfx.move(ring, receiver.getLocation());
            SkillModel.pose(ring, new Vector3f(0, way * (float) receiver.getHeight(), 0), new Vector3f(wide * (1 - 0.5f * way * way)), level, 1);
        });
    }
}
