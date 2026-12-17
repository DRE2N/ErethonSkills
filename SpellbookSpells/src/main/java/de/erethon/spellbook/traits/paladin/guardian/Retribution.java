package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Color;
import org.bukkit.Particle;
import org.bukkit.entity.LivingEntity;

/** The shield keeps part of what it blocked and returns it with the counter. A perfect block no longer heals. */
public class Retribution extends DisciplineTrait {

    private double stored;

    public Retribution(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public void raise() {
        stored = 0;
    }

    public void block(double prevented) {
        stored = Math.min(data.getDouble("maximum", 30), stored + prevented * data.getDouble("share", 0.5));
        caster.getWorld().spawnParticle(Particle.FLAME, caster.getLocation().add(0, 1.1, 0), (int) (stored / 4) + 1, 0.4, 0.4, 0.4, 0.01);
    }

    /** @return the kept damage, which is gone afterwards */
    public double release() {
        double released = stored;
        stored = 0;
        if (released > 1) {
            show(Telegraph.circle(caster.getLocation(), 3.2).volume(TelegraphVolume.SLASH).color(Color.fromRGB(0xFF7A2A)).strike(10));
        }
        return released;
    }
}
