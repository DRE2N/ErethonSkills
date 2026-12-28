package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.spellbook.spells.paladin.guardian.GuardianBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/** A well timed counter runs forward as a wave. A badly timed one does nothing. */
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

    public void release(Location origin, Vector direction) {
        show(Telegraph.lane(origin, direction, range(), halfWidth() * 2).volume(TelegraphVolume.WAVE).strike(12));
        SkillSound.play(origin, "guardian/wave", 1.2f, 0.9f);
        Location front = origin.clone().add(0, 1.1, 0);
        int steps = Math.max(1, (int) (range() / 1.6));
        repeat(1, 1, steps, () -> {
            front.add(direction.clone().multiply(1.6));
            SkillModel.thrust(look, front, direction, GuardianBaseSpell.THEME, "shield", (float) halfWidth() * 1.6f, 6);
            SkillModel.ring(look, front, direction, GuardianBaseSpell.THEME, 0.6f, (float) halfWidth() * 2.4f, 7);
        });
    }
}
