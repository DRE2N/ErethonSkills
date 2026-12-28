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

/** A Mangle that uses up wounds gives energy to allies nearby. Some of it is yours. */
@AllySupport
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
            SkillModel.flash(look, chest(target), chest(ally).toVector(), CutthroatBaseSpell.THEME, "beam_twist", 0.5f, 11);
            SkillModel.scatter(look, chest(ally), new Vector(0, 1, 0), CutthroatBaseSpell.THEME, "star", 5, 1.4, 0.7, 0.35f, 12);
            SkillSound.playTo(ally, "cutthroat/heart", 0.9f, 1.2f);
        }
        show(Telegraph.circle(target.getLocation(), 2.5).volume(TelegraphVolume.WAVE).strike(10).aura());
    }
}
