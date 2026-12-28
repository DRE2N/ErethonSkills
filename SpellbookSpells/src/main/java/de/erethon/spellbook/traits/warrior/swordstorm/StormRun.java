package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.spells.warrior.swordstorm.SwordstormBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/** Charging Slash carries its user along the lane. It needs longer to start and slows them meanwhile. */
public class StormRun extends DisciplineTrait {

    public StormRun(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public int charge() {
        return data.getInt("charge", 9);
    }

    public double range() {
        return data.getDouble("range", 7);
    }

    public int targets() {
        return data.getInt("targets", 3);
    }

    public void brace() {
        effect(caster, "Slow", charge(), 2);
    }

    public void run(Vector direction) {
        caster.setVelocity(direction.clone().multiply(data.getDouble("speed", 1.5)).setY(0.12));
        SkillSound.play(caster, "swordstorm/storm", 1f, 1.1f);
        repeat(1, 2, 5, () -> {
            SkillModel.ring(look, chest(caster), direction, SwordstormBaseSpell.THEME, 0.6f, 2.8f, 8);
            SkillModel.cut(look, chest(caster), direction, SwordstormBaseSpell.THEME, "crescent", 2.6f, (float) (Math.random() * 2 - 1), 6);
        });
    }
}
