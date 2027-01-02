package de.erethon.spellbook.traits.assassin.cutthroat;

import org.bukkit.entity.Entity;
import de.erethon.spellbook.AllySupport;
import org.bukkit.util.Vector;
import de.erethon.spellbook.spells.assassin.cutthroat.CutthroatBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/** Blood Craze makes allies around you faster, and their weapon hits make your heart beat as well. It no longer heals you when it starts. */
@AllySupport
public class PackFrenzy extends DisciplineTrait {

    public PackFrenzy(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    /** @return whether the hits of this ally count for the heart */
    public boolean runsWith(Entity other) {
        double radius = data.getDouble("radius", 7);
        return isAlly(other) && other.getWorld() == caster.getWorld()
                && other.getLocation().distanceSquared(caster.getLocation()) <= radius * radius;
    }

    public void rouse(int speedTicks) {
        double radius = data.getDouble("radius", 7);
        show(Telegraph.circle(caster.getLocation(), radius).volume(TelegraphVolume.WAVE).strike(14).aura());
        for (Player ally : allies(caster.getLocation(), radius)) {
            effect(ally, "Speed", (int) (speedTicks * data.getDouble("share", 0.6)), 1);
            SkillModel.flash(look, chest(caster), chest(ally).toVector(), CutthroatBaseSpell.THEME, "beam_twist", 0.4f, 10);
            SkillModel.ring(look, chest(ally), new Vector(0, 1, 0), CutthroatBaseSpell.THEME, 0.4f, 2.4f, 9);
            SkillSound.playTo(ally, "cutthroat/craze", 0.7f, 1.2f);
        }
        SkillModel.ring(look, caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), CutthroatBaseSpell.THEME, 0.8f, (float) radius * 2, 12);
    }
}
