package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.spells.warrior.swordstorm.SwordstormBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/** The harpoon pulls its user to the target. It hurts less and no longer slows. */
public class HookedPull extends DisciplineTrait {

    public HookedPull(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public double factor() {
        return data.getDouble("factor", 0.5);
    }

    public void pull(LivingEntity target) {
        Vector way = target.getLocation().toVector().subtract(caster.getLocation().toVector());
        double distance = way.length();
        if (distance < 2) return;
        double lift = Math.clamp(way.getY() * 0.12 + 0.28, 0.2, 0.9);
        caster.setVelocity(way.normalize().multiply(Math.min(1.7, 0.45 + distance * 0.16)).setY(lift));
        caster.setFallDistance(0);
        SkillSound.play(caster, "swordstorm/rise", 0.8f, 1.2f);
        SkillModel.flash(look, chest(caster), chest(target).toVector(), SwordstormBaseSpell.THEME, "beam_twist", 0.35f, 9);
        repeat(1, 3, 3, () -> SkillModel.ring(look, chest(caster), way, SwordstormBaseSpell.THEME, 0.5f, 2.2f, 7));
    }
}
