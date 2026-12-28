package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.spellbook.spells.paladin.guardian.GuardianBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/** Standing still for a moment builds a ward against the next hit. Every step breaks it. */
public class RootedStance extends DisciplineTrait {

    private Location spot;
    private int since;
    private int blockedUntil;
    private Telegraph ward;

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
            ward = show(Telegraph.circle(here, 1.1).volume(TelegraphVolume.DOME).aura().lasting(-1));
            Telegraph raised = ward;
            carry(caster, GuardianBaseSpell.THEME, "shield", 0.8f, 72000, () -> ward == raised);
            SkillModel.ring(look, here.clone().add(0, 0.2, 0), new Vector(0, 1, 0), GuardianBaseSpell.THEME, 2.8f, 0.8f, 8);
            SkillSound.play(caster, "guardian/raise", 0.7f, 0.8f);
        }
    }

    private void drop() {
        if (ward != null) ward.close();
        ward = null;
    }

    @Override
    public double onDamage(LivingEntity attacker, double damage, PDamageType type) {
        if (ward == null || attacker == null) return damage;
        drop();
        blockedUntil = now() + data.getInt("cooldown", 120);
        since = now();
        later(1, () -> caster.setVelocity(new Vector(0, Math.min(0, caster.getVelocity().getY()), 0)));
        SkillModel.pop(look, chest(caster), GuardianBaseSpell.THEME, "shell", 1f, 3f, 7);
        SkillModel.scatter(look, chest(caster), null, GuardianBaseSpell.THEME, "shard", 9, 1.8, 1, 0.45f, 9);
        SkillSound.play(caster, "guardian/block", 1f, 0.85f);
        return damage * data.getDouble("factor", 0.5);
    }
}
