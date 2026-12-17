package de.erethon.spellbook.traits.assassin.cutthroat;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/** Blood Craze makes allies around you faster. It no longer heals you when it starts. */
public class PackFrenzy extends DisciplineTrait {

    public PackFrenzy(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public void rouse(int speedTicks) {
        double radius = data.getDouble("radius", 7);
        show(Telegraph.circle(caster.getLocation(), radius).volume(TelegraphVolume.WAVE).strike(14).aura());
        for (Player ally : allies(caster.getLocation(), radius)) {
            effect(ally, "Speed", (int) (speedTicks * data.getDouble("share", 0.6)), 1);
        }
        caster.getWorld().playSound(caster.getLocation(), Sound.ENTITY_WOLF_GROWL, 0.8f, 0.7f);
    }
}
