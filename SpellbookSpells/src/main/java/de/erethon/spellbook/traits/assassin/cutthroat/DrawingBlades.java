package de.erethon.spellbook.traits.assassin.cutthroat;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.spells.assassin.cutthroat.CutthroatBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/** Whirling Blades reaches further and draws enemies in, already while it winds up. It starts later, throws nobody back and no longer spreads wounds. */
@Controls(Control.PULL)
public class DrawingBlades extends DisciplineTrait {

    public DrawingBlades(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public double radius() {
        return data.getDouble("radius", 5);
    }

    public int charge() {
        return data.getInt("charge", 18);
    }

    public void draw(LivingEntity target) {
        if (BossControl.apply(caster, target, 10)) return;
        Vector way = caster.getLocation().toVector().subtract(target.getLocation().toVector()).setY(0);
        double distance = way.length();
        if (distance > 1.8) SkillModel.flash(look, chest(target), chest(caster).toVector(), CutthroatBaseSpell.THEME, "beam_twist", 0.3f, 6);
        if (distance > 1.8) Spellbook.push(caster, target, way.normalize().multiply(Math.min(1.1, distance * 0.24)).setY(0.18));
    }
}
