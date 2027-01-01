package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.spells.paladin.guardian.GuardianBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

import java.util.Comparator;

/** Dodging forward rams the first enemy in the way. It costs devotion and the dodge ends there. */
@Controls({Control.KNOCKBACK, Control.SLOW})
public class RammingStep extends DisciplineTrait {

    public RammingStep(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @Override
    public void onDodge(Vector direction) {
        int cost = data.getInt("energy", 10);
        Vector facing = caster.getLocation().getDirection().setY(0);
        if (caster.getEnergy() < cost || facing.lengthSquared() < 0.0001
                || facing.normalize().dot(direction) < 0.7) return;
        boolean[] done = {false};
        repeat(1, 1, 7, () -> {
            if (done[0]) return;
            Location front = caster.getLocation().add(direction.clone().multiply(0.8));
            LivingEntity target = enemies(front, 1.5).stream()
                    .min(Comparator.comparingDouble(enemy -> enemy.getLocation().distanceSquared(front))).orElse(null);
            if (target == null) return;
            done[0] = true;
            caster.removeEnergy(cost);
            caster.setVelocity(new Vector(0, caster.getVelocity().getY(), 0));
            hurt(target, power("damage", 0.6, Attribute.ADVANTAGE_PHYSICAL), PDamageType.PHYSICAL);
            if (!BossControl.apply(caster, target, 45)) {
                Spellbook.push(caster, target, direction.clone().multiply(0.9).setY(0.25));
                effect(target, "Slow", 30, 1);
            }
            show(Telegraph.circle(target.getLocation(), 1.5).volume(TelegraphVolume.WAVE).strike(8));
            SkillModel.thrust(look, chest(target), direction, GuardianBaseSpell.THEME, "shield", 2.4f, 7);
            SkillModel.ring(look, chest(target), direction, GuardianBaseSpell.THEME, 0.4f, 3.2f, 8);
            SkillModel.scatter(look, chest(target), direction, GuardianBaseSpell.THEME, "shard", 8, 2, 0.6, 0.45f, 9);
            SkillSound.play(target, "guardian/bash", 1f, 0.9f);
        });
    }
}
