package de.erethon.spellbook.traits.assassin.cutthroat;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** A dodge leaves smoke behind. Enemies in it are slow and lose sight of you. Dodges are shorter. */
public class SmokeStep extends DisciplineTrait {

    public SmokeStep(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @Override
    public void onDodge(Vector direction) {
        Location center = caster.getLocation();
        double radius = data.getDouble("radius", 2.5);
        int duration = data.getInt("duration", 60);
        center.getWorld().playSound(center, Sound.BLOCK_FIRE_EXTINGUISH, 0.5f, 0.8f);
        repeat(1, 5, duration / 5, () -> center.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE,
                center.clone().add(0, 0.6, 0), 5, radius * 0.4, 0.4, radius * 0.4, 0.004));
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
