package de.erethon.spellbook.traits.assassin.cutthroat;

import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/** Whirling Blades reaches further and draws enemies in. It needs longer to start and no longer spreads wounds. */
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
        if (distance > 1.8) target.setVelocity(way.normalize().multiply(Math.min(1.1, distance * 0.24)).setY(0.18));
    }
}
