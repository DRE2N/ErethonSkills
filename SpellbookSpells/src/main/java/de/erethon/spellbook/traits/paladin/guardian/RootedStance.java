package de.erethon.spellbook.traits.paladin.guardian;


import org.bukkit.entity.Player;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.spells.paladin.guardian.ShieldStuds;
import de.erethon.spellbook.spells.paladin.guardian.GuardianBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/**
 * Standing still for a moment builds a ward against the next hit. It throws the attacker back and lights all studs.
 * Every step breaks it.
 */
public class RootedStance extends DisciplineTrait {

    private Location spot;
    private int since;
    private int blockedUntil;
    private Telegraph ward;
    private Telegraph innerWard;

    public RootedStance(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @Override
    protected void onTick() {
        Location here = caster.getLocation();
        if (spot == null || spot.getWorld() != here.getWorld() || spot.distanceSquared(here) > 0.12) {
            spot = here;
            since = now();
            drop();
            return;
        }
        if (ward == null && now() >= blockedUntil && now() - since >= data.getInt("standTicks", 30)) {
            ward = show(Telegraph.circle(here, 1.1).aura().lasting(-1));
            // Two rings close together, which no other ward has.
            innerWard = show(Telegraph.circle(here, 0.75).aura().lasting(-1));
            SkillModel.ring(look, here.clone().add(0, 0.2, 0), new Vector(0, 1, 0), GuardianBaseSpell.THEME, 2.4f, 0.8f, 8);
            SkillSound.play(caster, "guardian/raise", 0.7f, 0.8f);
        }
    }

    private void drop() {
        if (ward != null) ward.close();
        if (innerWard != null) innerWard.close();
        ward = null;
        innerWard = null;
    }

    @Override
    public double onDamage(LivingEntity attacker, double damage, PDamageType type) {
        if (ward == null || attacker == null || CombatSourceContext.isOverTime()) return damage;
        drop();
        blockedUntil = now() + data.getInt("cooldown", 120);
        since = now();
        later(1, () -> caster.setVelocity(new Vector(0, Math.min(0, caster.getVelocity().getY()), 0)));
        Vector toward = attacker.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        if (toward.lengthSquared() > 0.01) {
            toward.normalize();
            SkillModel.thrust(look, chest(caster).add(toward.clone().multiply(0.7)), toward, GuardianBaseSpell.THEME, "shield", 1.4f, 7);
        }
        SkillModel.scatter(look, chest(caster), null, GuardianBaseSpell.THEME, "shard", 4, 1.4, 1, 0.4f, 8);
        SkillSound.play(caster, "guardian/block", 1f, 0.85f);
        ShieldStuds.light(caster, ShieldStuds.MOST);
        boolean close = attacker.getLocation().distanceSquared(caster.getLocation()) < 25;
        if (close && Spellbook.canAttack(caster, attacker) && !BossControl.apply(caster, attacker, 20)) {
            Vector out = attacker.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
            if (out.lengthSquared() > 0.01) {
                out.normalize().multiply(attacker instanceof Player ? 0.4 : 0.7).setY(0.2);
                later(1, () -> Spellbook.push(caster, attacker, out));
            }
        }
        return damage * data.getDouble("factor", 0.5);
    }
}
