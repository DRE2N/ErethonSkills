package de.erethon.spellbook.traits.paladin.guardian;

import org.bukkit.Location;
import de.erethon.spellbook.spells.vfx.LooseProp;
import org.bukkit.util.Vector;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.spells.paladin.guardian.ShieldStuds;
import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.spells.paladin.guardian.GuardianBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;

/**
 * A dodged hit puts a guard around the nearest ally. It takes half of the next hit, throws the attacker back and lights
 * studs on the shield of the caster. Dodges are shorter.
 */
@AllySupport
public class PassedGuard extends DisciplineTrait implements Listener {

    private LivingEntity guarded;
    private int until;
    private Telegraph sign;

    public PassedGuard(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @Override
    public void onEvade(Entity attacker) {
        Player ally = nearestAlly(data.getDouble("radius", 10));
        if (ally == null) return;
        int duration = data.getInt("duration", 60);
        if (sign != null) sign.close();
        guarded = ally;
        until = now() + duration;
        sign = show(Telegraph.circle(ally.getLocation(), 1.2).aura().follow(ally).lasting(duration).timer());
        int end = until;
        Location start = place(ally);
        LooseProp.show(look, "passed_guard", start, 0.8 * Math.max(0.9, ally.getWidth() / 0.6), duration, prop -> {
            if (!usable() || guarded != ally || until != end || !LooseProp.carries(ally, start)) return false;
            prop.move(place(ally));
            return true;
        });
        SkillModel.flash(look, chest(caster), chest(ally).toVector(), GuardianBaseSpell.THEME, "beam_twist", 0.3f, 7);
        SkillSound.play(ally, "guardian/raise", 1f, 1.1f);
    }

    private static Location place(LivingEntity ally) {
        Location at = ally.getLocation().add(0, ally.getHeight() * 0.28, 0);
        at.setPitch(0);
        return at;
    }

    /** Whoever struck at the guarded one runs into the shield. */
    private void throwBack(EntityDamageEvent event) {
        if (!(event instanceof EntityDamageByEntityEvent blow) || !(blow.getDamager() instanceof LivingEntity attacker)
                || !Spellbook.canAttack(caster, attacker) || attacker.getLocation().distanceSquared(guarded.getLocation()) > 25
                || BossControl.apply(caster, attacker, 15)) return;
        Vector out = attacker.getLocation().toVector().subtract(guarded.getLocation().toVector()).setY(0);
        if (out.lengthSquared() > 0.01) Spellbook.push(caster, attacker, out.normalize().multiply(attacker instanceof Player ? 0.4 : 0.7).setY(0.2));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamaged(EntityDamageEvent event) {
        if (guarded == null || event.getEntity() != guarded || until <= now() || event.getDamage() <= 0 || CombatSourceContext.isOverTime()) return;
        event.setDamage(event.getDamage() * data.getDouble("factor", 0.5));
        SkillModel.scatter(look, chest(guarded), null, GuardianBaseSpell.THEME, "shard", 4, 1.4, 1, 0.4f, 8);
        SkillSound.play(guarded, "guardian/block", 1f, 1.15f);
        SkillSound.playTo(caster, "guardian/block", 0.5f, 1.5f);
        SkillModel.flash(look, chest(guarded), chest(caster).toVector(), GuardianBaseSpell.THEME, "beam_glow", 0.3f, 7);
        ShieldStuds.light(caster, data.getInt("studs", 2));
        throwBack(event);
        guarded = null;
        if (sign != null) sign.close();
    }
}
