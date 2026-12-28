package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.spells.paladin.guardian.GuardianBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;

/** A dodged hit puts a guard around the nearest ally, which takes half of the next hit. Dodges are shorter. */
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
        sign = show(Telegraph.circle(ally.getLocation(), 1.2).volume(TelegraphVolume.DOME).aura().follow(ally).lasting(duration).timer());
        int end = until;
        carry(ally, GuardianBaseSpell.THEME, "shield", 0.9f, duration, () -> guarded == ally && until == end);
        SkillModel.flash(look, chest(caster), chest(ally).toVector(), GuardianBaseSpell.THEME, "beam_twist", 0.4f, 8);
        SkillSound.play(ally, "guardian/raise", 1f, 1.1f);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamaged(EntityDamageEvent event) {
        if (guarded == null || event.getEntity() != guarded || until <= now() || event.getDamage() <= 0) return;
        event.setDamage(event.getDamage() * data.getDouble("factor", 0.5));
        SkillModel.pop(look, chest(guarded), GuardianBaseSpell.THEME, "shell", 1f, 2.8f, 7);
        SkillModel.scatter(look, chest(guarded), null, GuardianBaseSpell.THEME, "shard", 8, 1.6, 1, 0.45f, 9);
        SkillSound.play(guarded, "guardian/block", 1f, 1.15f);
        guarded = null;
        if (sign != null) sign.close();
    }
}
