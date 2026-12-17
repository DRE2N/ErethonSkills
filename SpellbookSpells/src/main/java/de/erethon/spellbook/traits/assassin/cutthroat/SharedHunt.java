package de.erethon.spellbook.traits.assassin.cutthroat;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.Collection;

/** A Mangle that uses up wounds gives energy to allies nearby. Some of it is yours. */
public class SharedHunt extends DisciplineTrait {

    public SharedHunt(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public void share(LivingEntity target) {
        Collection<Player> allies = allies(caster.getLocation(), data.getDouble("radius", 10));
        if (allies.isEmpty()) return;
        caster.removeEnergy(Math.min(caster.getEnergy(), data.getInt("cost", 10)));
        for (Player ally : allies) {
            ally.addEnergy(data.getInt("energy", 15));
            ally.getWorld().spawnParticle(Particle.CRIMSON_SPORE, ally.getLocation().add(0, 1, 0), 12, 0.3, 0.5, 0.3, 0.02);
            ally.playSound(ally.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 0.7f);
        }
        show(Telegraph.circle(target.getLocation(), 2.5).volume(TelegraphVolume.WAVE).strike(10).aura());
    }
}
