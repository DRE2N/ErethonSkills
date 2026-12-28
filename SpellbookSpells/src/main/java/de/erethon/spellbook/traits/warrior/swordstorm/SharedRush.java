package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.spells.warrior.swordstorm.SwordstormBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

import java.util.Comparator;

/** The healing of Adrenaline Rush goes to a hurt ally nearby. Without one, half of it is lost. */
@AllySupport
public class SharedRush extends DisciplineTrait {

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

    public double factor(LivingEntity receiver) {
        return receiver == caster ? data.getDouble("aloneFactor", 0.5) : data.getDouble("allyFactor", 1.3);
    }

    public void shared(LivingEntity receiver) {
        SkillModel.flash(look, chest(caster), chest(receiver).toVector(), SwordstormBaseSpell.THEME, "beam_twist", 0.4f, 9);
        SkillModel.scatter(look, chest(receiver), new Vector(0, 1, 0), SwordstormBaseSpell.THEME, "star", 4, 1.2, 0.6, 0.35f, 12);
    }
}
