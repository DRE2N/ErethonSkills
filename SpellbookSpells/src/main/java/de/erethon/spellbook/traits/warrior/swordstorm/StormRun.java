package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Sound;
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
        caster.getWorld().playSound(caster.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_1, 0.6f, 1.3f);
    }
}
