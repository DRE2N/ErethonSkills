package de.erethon.spellbook.traits.assassin.cutthroat;

import de.erethon.spellbook.combat.Impact;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.spells.assassin.cutthroat.CutthroatBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Dodging past enemies wounds them and makes the next weapon hit the strong third one. It costs energy as soon as it cuts someone. */
public class RazorStep extends DisciplineTrait {

    public RazorStep(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @Override
    public void onDodge(Vector direction) {
        int cost = data.getInt("energy", 10);
        if (caster.getEnergy() < cost) return;
        Set<UUID> cut = new HashSet<>();
        boolean[] primed = {false};
        repeat(1, 1, 8, () -> {
            for (LivingEntity enemy : enemies(caster.getLocation(), data.getDouble("radius", 1.6))) {
                if (!cut.add(enemy.getUniqueId())) continue;
                if (cut.size() == 1) caster.removeEnergy(cost);
                if (!hurt(enemy, power("damage", 0.4, Attribute.ADVANTAGE_PHYSICAL), PDamageType.PHYSICAL)) continue;
                Impact.LIGHT.land(caster, enemy, direction, null);
                CutthroatBasicAttack hunter = CutthroatBasicAttack.of(caster);
                if (hunter != null && !primed[0]) hunter.prime();
                primed[0] = true;
                effect(enemy, "Bleeding", data.getInt("woundTicks", 120), 1);
                SkillModel.cut(look, chest(enemy), direction, CutthroatBaseSpell.THEME, "rake", 1.6f, cut.size() % 2 == 0 ? 0.5f : -0.5f, 6);
                SkillSound.play(enemy, "cutthroat/hit", 0.7f, 1.3f);
            }
        });
    }
}
