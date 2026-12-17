package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.Sound;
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
        origin.getWorld().playSound(origin, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.35f, 1.6f);
    }
}
