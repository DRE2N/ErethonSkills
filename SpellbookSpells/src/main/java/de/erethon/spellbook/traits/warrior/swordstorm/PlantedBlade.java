package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.spells.warrior.swordstorm.SwordstormBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/** A block at the last moment stops a hit almost entirely and throws the attacker back. A late one stops less. */
@Controls(Control.KNOCKBACK)
public class PlantedBlade extends DisciplineTrait {

    public PlantedBlade(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public boolean isPerfect(int heldTicks) {
        return heldTicks <= data.getInt("window", 8);
    }

    public double factor(boolean perfect) {
        return perfect ? data.getDouble("perfectFactor", 0.1) : data.getDouble("lateFactor", 0.65);
    }

    public void deflect(LivingEntity attacker) {
        Location spot = caster.getLocation();
        later(1, () -> {
            if (!attacker.isValid() || attacker.getWorld() != spot.getWorld()
                    || attacker.getLocation().distanceSquared(spot) > 25) return;
            if (BossControl.apply(caster, attacker, 30)) return;
            Vector away = attacker.getLocation().toVector().subtract(spot.toVector()).setY(0);
            if (away.lengthSquared() > 0.01) Spellbook.push(caster, attacker, away.normalize().multiply(0.8).setY(0.25));
        });
        caster.addEnergy(data.getInt("energy", 10));
        show(Telegraph.circle(spot, 2).volume(TelegraphVolume.LIGHTNING).strike(8).aura());
        Vector way = chest(attacker).toVector().subtract(chest(caster).toVector());
        if (way.lengthSquared() < 0.01) way = caster.getLocation().getDirection();
        Location edge = chest(caster).add(way.clone().normalize().multiply(0.9));
        SkillModel.pop(look, edge, SwordstormBaseSpell.THEME, "star", 0.4f, 2.2f, 6);
        SkillModel.ring(look, edge, way, SwordstormBaseSpell.THEME, 0.3f, 3.4f, 8);
        SkillModel.scatter(look, edge, way, SwordstormBaseSpell.THEME, "shard", 12, 2.4, 0.7, 0.5f, 9);
        SkillSound.play(spot, "swordstorm/parry", 1.2f, 0.8f);
        SkillSound.playTo(caster, "swordstorm/ready", 0.8f, 1.3f);
    }
}
