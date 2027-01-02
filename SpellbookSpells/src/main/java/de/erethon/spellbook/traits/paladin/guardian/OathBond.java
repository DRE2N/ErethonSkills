package de.erethon.spellbook.traits.paladin.guardian;


import de.erethon.spellbook.spells.paladin.guardian.ShieldStuds;
import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.spells.paladin.guardian.GuardianBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;

/**
 * The first ally a Wave of Healing reaches is bound to the caster. Part of what hits them hits the caster instead, and
 * lights a stud on their shield.
 */
@AllySupport
public class OathBond extends DisciplineTrait implements Listener {

    private LivingEntity bound;
    private int until;
    private Telegraph sign;
    private int litAt = -1000;

    public OathBond(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public void bind(LivingEntity ally) {
        int duration = data.getInt("duration", 120);
        if (sign != null) sign.close();
        bound = ally;
        until = now() + duration;
        sign = sign(ally, 1.2, duration);
        int end = until;

        link(ally, GuardianBaseSpell.THEME, 0.22f, duration, () -> bound == ally && until == end && holds());
    }



    private boolean holds() {
        double radius = data.getDouble("radius", 10);
        return bound != null && until > now() && usable() && bound.getWorld() == caster.getWorld()
                && bound.getLocation().distanceSquared(caster.getLocation()) <= radius * radius;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamaged(EntityDamageEvent event) {
        if (event.getEntity() != bound || event.getDamage() <= 0 || !holds()) return;
        double share = data.getDouble("share", 0.35);
        double taken = event.getFinalDamage() * share;
        // The bond never kills its keeper.
        if (caster.getHealth() - taken < 1) return;
        event.setDamage(event.getDamage() * (1 - share));
        caster.setHealth(caster.getHealth() - taken);
        caster.playHurtAnimation(0);
        // The link swells with what runs through it.
        SkillModel.flash(look, chest(bound), chest(caster).toVector(), GuardianBaseSpell.THEME, "beam", 0.5f, 7);
        SkillModel.scatter(look, chest(caster), null, GuardianBaseSpell.THEME, "shard", 3, 1, 1, 0.3f, 8);
        SkillSound.play(caster, "guardian/block", 0.7f, 0.75f);
        // What the keeper takes for somebody else makes their own shield stronger.
        if (now() - litAt < data.getInt("studTicks", 20)) return;
        litAt = now();
        ShieldStuds.light(caster, 1);
    }
}
