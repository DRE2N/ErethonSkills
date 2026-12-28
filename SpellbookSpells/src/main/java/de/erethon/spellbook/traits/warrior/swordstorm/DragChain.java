package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.spells.warrior.swordstorm.SwordstormBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** The harpoon deals no damage. Instead it marks the target, and the first hit of every ally on it gives both energy. */
@AllySupport
public class DragChain extends DisciplineTrait implements Listener {

    private final Set<UUID> rewarded = new HashSet<>();
    private LivingEntity marked;
    private int until;
    private Telegraph sign;

    public DragChain(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public void mark(LivingEntity target) {
        int duration = data.getInt("duration", 80);
        if (sign != null) sign.close();
        rewarded.clear();
        marked = target;
        until = now() + duration;
        sign = sign(target, 1.3, duration);
        int end = until;
        carry(target, SwordstormBaseSpell.THEME, "reticle_full", 1f, duration, () -> marked == target && until == end);
        SkillSound.play(target, "swordstorm/hook", 1f, 0.85f);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (marked == null || until <= now() || event.getEntity() != marked || !isWeaponHit(event)
                || !isAlly(event.getDamager()) || !rewarded.add(event.getDamager().getUniqueId())) return;
        int energy = data.getInt("energy", 10);
        ((LivingEntity) event.getDamager()).addEnergy(energy);
        caster.addEnergy(energy);
        LivingEntity helper = (LivingEntity) event.getDamager();
        SkillModel.flash(look, chest(marked), chest(helper).toVector(), SwordstormBaseSpell.THEME, "beam_twist", 0.4f, 9);
        SkillModel.flash(look, chest(marked), chest(caster).toVector(), SwordstormBaseSpell.THEME, "beam_twist", 0.4f, 9);
        SkillModel.scatter(look, chest(marked), null, SwordstormBaseSpell.THEME, "shard", 7, 1.6, 1, 0.4f, 9);
        SkillSound.play(marked, "swordstorm/hook", 0.8f, 1.3f);
    }
}
