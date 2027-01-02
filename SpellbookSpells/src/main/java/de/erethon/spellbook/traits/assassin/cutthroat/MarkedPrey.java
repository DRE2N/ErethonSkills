package de.erethon.spellbook.traits.assassin.cutthroat;

import de.erethon.spellbook.spells.vfx.FlatSign;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.combat.HealingContext;
import org.bukkit.util.Vector;
import de.erethon.spellbook.spells.assassin.cutthroat.CutthroatBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

/** Precise Stab hits less hard, but shows allies the prey. Their next hits on it hurt more and wound, and the last one throws it off balance. */
@AllySupport
public class MarkedPrey extends DisciplineTrait implements Listener {

    private LivingEntity prey;
    private int until;
    private int left;
    private Telegraph sign;
    private FlatSign claws;
    /** The picture has this many claws. */
    private static final int MOST_CLAWS = 3;

    public MarkedPrey(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public double factor() {
        return data.getDouble("factor", 0.7);
    }

    public void mark(LivingEntity target) {
        int duration = data.getInt("duration", 100);
        if (sign != null) sign.close();
        prey = target;
        until = now() + duration;
        left = data.getInt("hits", 3);
        sign = sign(target, 1.3, duration);
        int end = until;
        claws = FlatSign.carry(look, target, CutthroatBaseSpell.THEME, picture(), 0.8f, 1.1, duration,
                () -> usable() && prey == target && until == end && left > 0);
    }

    /** As many claws as hits are left. */
    private String picture() {
        return "prey_" + Math.clamp(left, 1, MOST_CLAWS);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (prey == null || left <= 0 || until <= now() || event.getEntity() != prey || !isWeaponHit(event)
                || !isAlly(event.getDamager())) return;
        double bonus = power("damage", 0.45, Attribute.ADVANTAGE_PHYSICAL) * caster.damageDealtFactor() * HealingContext.playerFactor(event);
        event.setDamage(event.getDamage() + (prey instanceof Player ? bonus * 0.6 : bonus));
        effect(prey, "Bleeding", data.getInt("woundTicks", 100), 1);
        Vector way = chest(prey).toVector().subtract(event.getDamager().getLocation().toVector()).setY(0.3);
        SkillModel.cut(look, chest(prey), way, CutthroatBaseSpell.THEME, "rake", 1.8f, left % 2 == 0 ? 0.7f : -0.7f, 6);
        SkillModel.scatter(look, chest(prey), way, CutthroatBaseSpell.THEME, "shard", 6, 1.6, 0.7, 0.4f, 8);
        SkillSound.play(prey, "cutthroat/deep", 0.8f, 1.1f);
        if (--left > 0) {
            claws.show(picture());
            return;
        }
        if (sign != null) sign.close();
        LivingEntity caught = prey;
        later(1, () -> Spellbook.getInstance().getOpenings().throwOff(caster, caught));
    }
}
