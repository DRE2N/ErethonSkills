package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.aoe.telegraph.Telegraph;

import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/** The bash runs ahead as a wave instead of carrying the caster. Every lit stud sends it farther. */
public class ShieldWave extends DisciplineTrait {

    public ShieldWave(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public double range() {
        return data.getDouble("range", 8);
    }

    public double halfWidth() {
        return data.getDouble("width", 2.4) / 2;
    }

    public int targets() {
        return data.getInt("targets", 5);
    }

    public void release(Location origin, Vector direction, double reach) {
        show(Telegraph.lane(origin, direction, reach, halfWidth() * 2).strike(12));
        SkillSound.play(origin, "guardian/wave", 1.2f, 0.9f);
    }
}
