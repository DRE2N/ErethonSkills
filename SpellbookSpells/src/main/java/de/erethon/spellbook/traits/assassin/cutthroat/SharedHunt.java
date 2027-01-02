package de.erethon.spellbook.traits.assassin.cutthroat;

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

import java.util.Collection;

/** Each Wound that Mangle rips out gives energy to allies nearby. Some of it is yours. */
@AllySupport
public class SharedHunt extends DisciplineTrait {

    public SharedHunt(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    /** @param ripped which Wound of this Mangle it is, starting with 1 */
    public void share(LivingEntity target, int ripped, int most) {
        Collection<Player> allies = allies(caster.getLocation(), data.getDouble("radius", 10));
        if (allies.isEmpty()) return;
        if (ripped == 1) caster.removeEnergy(Math.min(caster.getEnergy(), data.getInt("cost", 10)));
        int energy = data.getInt("energy", 15);
        int part = Math.round((float) energy * ripped / most) - Math.round((float) energy * (ripped - 1) / most);
        for (Player ally : allies) {
            ally.addEnergy(part);
            SkillModel.flash(look, chest(target), chest(ally).toVector(), CutthroatBaseSpell.THEME, "beam_twist", 0.5f, 11);
            SkillModel.scatter(look, chest(ally), new Vector(0, 1, 0), CutthroatBaseSpell.THEME, "star", 2, 1.4, 0.7, 0.35f, 12);
            SkillSound.playTo(ally, "cutthroat/heart", 0.9f, 1 + 0.1f * ripped);
        }
        if (ripped == 1) show(Telegraph.circle(target.getLocation(), 2.5).volume(TelegraphVolume.WAVE).strike(10).aura());
    }
}
