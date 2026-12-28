package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Color;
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
        double maximum = Spellbook.byHealth(caster, data.getDouble("maximum", 60));
        stored = Math.min(maximum, stored + prevented * data.getDouble("share", 0.5));
        float full = (float) (stored / maximum);
        SkillModel.pop(look, chest(caster), "hierophant", "flare", 0.4f, 0.8f + 1.6f * full, 8);
        SkillModel.scatter(look, chest(caster), null, "hierophant", "shard", 2 + (int) (6 * full), 1.4, 1, 0.4f, 10);
    }

    /** @return the kept damage, which is gone afterwards */
    public double release() {
        double released = stored;
        stored = 0;
        if (released > 1) {
            SkillModel.ring(look, chest(caster), caster.getLocation().getDirection(), "hierophant", 0.6f, 5f, 9);
            SkillModel.scatter(look, chest(caster), caster.getLocation().getDirection(), "hierophant", "shard", 12, 3, 0.7, 0.6f, 11);
            SkillSound.play(caster, "hierophant/hit", 1f, 0.8f);
            show(Telegraph.circle(caster.getLocation(), 3.2).volume(TelegraphVolume.SLASH).color(Color.fromRGB(0xFF7A2A)).strike(10));
        }
        return released;
    }
}
