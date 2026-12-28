package de.erethon.spellbook.traits.assassin.cutthroat;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** A dodge leaves smoke behind. Enemies in it are slow and lose sight of you. Dodges are shorter. */
@Controls(Control.SLOW)
public class SmokeStep extends DisciplineTrait {

    public SmokeStep(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @Override
    public void onDodge(Vector direction) {
        Location center = caster.getLocation();
        double radius = data.getDouble("radius", 2.5);
        int duration = data.getInt("duration", 60);
        SkillSound.play(center, "shadow/fade", 0.9f, 0.8f);
        SkillModel.pop(look, center.clone().add(0, 0.9, 0), "shadow", "shell", 0.4f, (float) radius * 1.8f, 9);
        repeat(1, 4, duration / 4, () -> {
            double angle = Math.random() * Math.PI * 2;
            double out = Math.sqrt(Math.random()) * radius * 0.8;
            Location puff = center.clone().add(Math.cos(angle) * out, 0.3, Math.sin(angle) * out);
            SkillModel.pop(look, puff.clone().add(0, 0.4, 0), "shadow", "orb", 0.3f, 1.7f, 14);
            SkillModel.scatter(look, puff, new Vector(0, 1, 0), "shadow", "shard", 2, 1.8, 0.4, 0.7f, 16);
        });
        zone(Telegraph.circle(center, radius), center, radius,
                enemy -> enemy != caster && Spellbook.canAttack(caster, enemy), duration, 10, enemy -> {
                    effect(enemy, "Slow", 15, 1);
                    if (enemy instanceof Player) {
                        effect(enemy, "Blindness", 20, 1);
                    } else if (enemy instanceof Mob mob && mob.getTarget() == caster && !BossControl.apply(caster, mob, 0)) {
                        mob.setTarget(null);
                    }
                });
    }
}
