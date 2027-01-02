package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.warrior.swordstorm.SwordstormBaseSpell;
import de.erethon.spellbook.traits.DisciplineTrait;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/**
 * Every hit the sword blocks stays in the blade, a perfect block counts twice. Letting go throws all of it back at once as a
 * wave. A block that is not perfect stops less.
 */
@Controls(Control.KNOCKBACK)
public class PlantedBlade extends DisciplineTrait {

    private static final int WAVES = 3;

    private int stored;

    public PlantedBlade(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    /** How many ticks after it was raised a block is still perfect. */
    public int window() {
        return data.getInt("window", 8);
    }

    public double lateFactor() {
        return data.getDouble("lateFactor", 0.65);
    }

    private int most() {
        return Math.max(1, data.getInt("mostStored", 4));
    }

    public void store(int hits) {
        int before = stored;
        stored = Math.min(most(), stored + hits);
        if (stored == before) return;
        caster.addEnergy(data.getInt("energy", 10));
        float full = stored / (float) most();
        Location blade = chest(caster).add(caster.getLocation().getDirection().setY(0).multiply(0.8));
        SkillModel.ring(look, blade, caster.getLocation().getDirection(), SwordstormBaseSpell.THEME, 1.8f, 0.4f + 0.6f * full, 7);
        SkillSound.playTo(caster, "swordstorm/ready", 0.8f, 0.8f + 0.8f * full);
    }

    /** The guard goes down and everything in the blade goes forward. */
    public void release() {
        if (stored == 0) return;
        double share = stored / (double) most();
        int hits = stored;
        stored = 0;
        double reach = data.getDouble("waveReach", 6) * (0.6 + 0.4 * share);
        double angle = data.getDouble("waveAngle", 70);
        Vector way = caster.getLocation().getDirection().setY(0);
        way = way.lengthSquared() < 1.0E-4 ? new Vector(0, 0, 1) : way.normalize();
        caster.swingMainHand();
        show(Telegraph.cone(caster.getLocation(), reach, angle, way).strike(8));
        showWaves(caster.getLocation(), way, reach, hits, (float) share);
        SkillSound.play(caster, hits >= most() ? "swordstorm/storm" : "swordstorm/wave", 1.1f, 1.1f - 0.2f * (float) share);
        double damage = hits * power("waveDamage", 0.45, Attribute.ADVANTAGE_PHYSICAL);
        Impact impact = hits >= most() ? Impact.HEAVY : Impact.MEDIUM;
        for (LivingEntity enemy : enemies(caster.getLocation(), reach)) {
            Vector toward = enemy.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
            if (toward.length() > 0.8 && Math.toDegrees(toward.angle(way)) > angle / 2 || !hurt(enemy, damage, PDamageType.PHYSICAL)) continue;
            impact.land(caster, enemy, way, null);
            SkillSound.play(enemy, "swordstorm/hit", 0.9f, 0.9f);
            if (BossControl.apply(caster, enemy, 10 * hits) || Spellbook.getInstance().getOpenings().isAirborne(enemy)) continue;
            Spellbook.push(caster, enemy, way.clone().multiply(0.35 + 0.55 * share).setY(0.25));
        }
    }

    /** Flat waves that roll out one after another, more and larger ones the more the blade has held. */
    private void showWaves(Location from, Vector way, double reach, int hits, float share) {
        for (int i = 0; i < Math.min(WAVES, hits); i++) {
            double far = reach * (1 - 0.22 * i);
            float size = (float) far * (0.35f + 0.2f * share);
            repeat(1 + i * 3, 1, 1, () -> SkillModel.fly(look, from.clone().add(way.clone().multiply(0.8)).add(0, 0.45, 0), way.clone().multiply(far - 1.2),
                    SwordstormBaseSpell.THEME, "crescent", size, size * 2, 8));
        }
    }

    @Override
    protected void onRemove() {
        stored = 0;
        super.onRemove();
    }
}
