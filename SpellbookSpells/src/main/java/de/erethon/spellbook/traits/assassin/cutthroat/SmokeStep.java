package de.erethon.spellbook.traits.assassin.cutthroat;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphStyle;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** A dodge leaves smoke behind. Enemies in it are slow and lose sight of you, so a Precise Stab on them counts as from behind. Dodges are shorter. */
@Controls(Control.SLOW)
public class SmokeStep extends DisciplineTrait {

    private Location cloud;
    private int until;
    private int nextBySkill;

    public SmokeStep(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    /** @return whether the target stands in the smoke of this caster */
    public static boolean hides(LivingEntity caster, LivingEntity target) {
        SmokeStep trait = find(caster, SmokeStep.class);
        if (trait == null || trait.cloud == null || trait.until <= now() || trait.cloud.getWorld() != target.getWorld()) return false;
        double reach = trait.data.getDouble("radius", 2.5) + target.getWidth() / 2;
        return trait.cloud.distanceSquared(target.getLocation()) <= reach * reach;
    }

    /** Dashes come so quickly that the smoke would never clear. */
    @Override
    public void onDodgeSkill(Vector direction) {
        if (now() < nextBySkill) return;
        nextBySkill = now() + data.getInt("skillGap", 40);
        onDodge(direction);
    }

    @Override
    public void onDodge(Vector direction) {
        Location center = caster.getLocation();
        double radius = data.getDouble("radius", 2.5);
        int duration = data.getInt("duration", 60);
        cloud = center;
        until = now() + duration;
        SkillSound.play(center, "shadow/fade", 0.9f, 0.8f);
        Telegraph smoke = Telegraph.circle(center, radius).volume(TelegraphVolume.SMOKE);
        zone(smoke, center, radius,
                enemy -> enemy != caster && Spellbook.canAttack(caster, enemy), duration, 10, enemy -> {
                    effect(enemy, "Slow", 15, 1);
                    if (enemy instanceof Player) {
                        effect(enemy, "Blindness", 20, 1);
                    } else if (enemy instanceof Mob mob && mob.getTarget() == caster && !BossControl.apply(caster, mob, 0)) {
                        mob.setTarget(null);
                    }
                });
        // Smoke is not red like the rest of a Cutthroat.
        smoke.style(TelegraphStyle.SHADOW);
    }
}
