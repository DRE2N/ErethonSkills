package de.erethon.spellbook.spells.assassin.shadow;

import org.bukkit.util.Vector;
import org.bukkit.Location;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.spells.vfx.LooseProp;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.assassin.AssassinBaseSpell;
import org.bukkit.entity.LivingEntity;

public class ShadowBaseSpell extends AssassinBaseSpell {

    public static final String THEME = "shadow";
    private static final int STAB_TICKS = 7;

    public ShadowBaseSpell(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
    }

    /** The weapon of the caster goes into something. It stays for a moment, even if the skill is over. */
    public static void stab(SkillLook look, LivingEntity caster, Location at, Vector way, double size) {
        SkillProp blade = LooseProp.show(look, "shadow_dagger", at, size, STAB_TICKS, null);
        wieldPlain(blade, caster);
        blade.turn(way);
        blade.pose("stab");
    }

    /** Only the weapon of the caster is a body. The light around it is flat. */
    static void wieldPlain(SkillProp dagger, LivingEntity caster) {
        dagger.wield("blade", HeldWeapon.of(caster), 1);
        dagger.hide("trail");
        dagger.hide("spark");
    }

    /** A short, thin line of light through the place that is hit. */
    public static void needle(SkillLook look, Location at, Vector way, double length, float width, int ticks) {
        if (way.lengthSquared() < 0.0001) return;
        Vector half = way.clone().normalize().multiply(length / 2);
        SkillModel.flash(look, at.clone().subtract(half), at.toVector().add(half), THEME, "beam", width, ticks);
    }
}
