package de.erethon.spellbook.traits.paladin.guardian;


import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.combat.CombatSourceContext;
import org.bukkit.util.Vector;
import de.erethon.spellbook.spells.paladin.guardian.GuardianBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;

/**
 * Wave of Healing heals a little at once and leaves the rest on the ground where it turns around, for whoever stays
 * there.
 */
@AllySupport
public class HealingGround extends DisciplineTrait {



    public HealingGround(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public double instant() {
        return data.getDouble("instant", 0.6);
    }

    public void spread(Location center, double healing) {
        double radius = data.getDouble("radius", 3.5);
        int pulses = data.getInt("pulses", 5);
        double each = healing * data.getDouble("ground", 0.6) / pulses;
        repeat(1, 20, pulses, () -> {
            SkillModel.ring(look, center.clone().add(0, 0.25, 0), new Vector(0, 1, 0), GuardianBaseSpell.THEME, 0.6f, (float) radius * 2, 14);
            SkillSound.play(center, "guardian/heal", 0.5f, 0.9f);
        });
        zone(Telegraph.circle(center, radius).aura(), center, radius,
                entity -> (entity == caster || isAlly(entity)) && entity.getLocation().distanceSquared(center) <= radius * radius + 1,
                pulses * 20, 20, entity -> {
                    double amount = Math.min(each, entity.getMaxHealth() * 0.1);
                    CombatSourceContext.heal(this, entity, HealingContext.isPlayerCombat(caster, entity) ? amount * data.getDouble("playerCombatMultiplier", 0.65) : amount);
                    SkillModel.scatter(look, entity.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), GuardianBaseSpell.THEME, "star", 3, entity.getHeight(), 0.4, 0.3f, 14);
                });
    }
}
