package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.Sound;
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
            here.getWorld().playSound(here, Sound.ITEM_ARMOR_EQUIP_IRON, 0.8f, 0.7f);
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
        caster.getWorld().playSound(caster.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.0f, 0.8f);
        return damage * data.getDouble("factor", 0.5);
    }
}
