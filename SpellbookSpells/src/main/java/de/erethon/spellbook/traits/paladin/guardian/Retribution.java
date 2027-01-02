package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.spellbook.spells.paladin.guardian.ShieldOfFaith;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.spells.vfx.LooseProp;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.aoe.telegraph.Telegraph;

import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/**
 * The shield keeps part of what it blocked. It breaks out around the first enemy the bash meets. A bash with three lit
 * studs no longer heals.
 */
public class Retribution extends DisciplineTrait {

    private static final int BLADES = 6;
    private static final int BURST_TICKS = 9;
    /** How far the blades fly at size 1. */
    private static final double MODEL_RADIUS = 3.2;

    private double stored;
    private SkillProp blades;
    private int shown;
    private Location burst;

    public Retribution(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public void raise() {
        stored = 0;
        blades = null;
        burst = null;
        shown = 0;
    }

    public void block(double prevented) {
        double maximum = Spellbook.byHealth(caster, data.getDouble("maximum", 60), data.getDouble("gearShare", 0.2));
        stored = Math.min(maximum, stored + prevented * data.getDouble("share", 0.5));
        collect((int) Math.ceil(BLADES * stored / maximum));
    }

    /** What was blocked sticks in the shield as broken blades, more of them the more it kept. */
    private void collect(int count) {
        if (count == 0) return;
        if (blades == null) {
            Location start = place();
            SkillProp[] mine = {null};
            blades = mine[0] = LooseProp.show(look, "retribution_blades", start, 0.9, 200, prop -> {
                if (!usable() || blades != mine[0] || !LooseProp.carries(caster, start) || burst == null && !isRaised()) return false;
                if (burst == null) prop.move(place());
                return true;
            });
            for (int i = 1; i <= BLADES; i++) blades.hide("blade_" + i);
        }
        while (shown < count) blades.show("blade_" + ++shown);
        blades.play("more", 5, "idle");
    }

    private Location place() {
        Location at = caster.getLocation();
        at.setPitch(0);
        return at.add(at.getDirection().multiply(1.2)).add(0, 0.9, 0);
    }

    private boolean isRaised() {
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            if (spell instanceof ShieldOfFaith shield && shield.isActing()) return true;
        }
        return false;
    }

    /** How far what was kept breaks out around the first enemy the bash meets. */
    public double radius() {
        return data.getDouble("radius", 3.5);
    }

    /** @return the kept damage, which is gone afterwards */
    public double release() {
        double released = stored;
        stored = 0;
        return released;
    }

    /** The moment it breaks out. */
    public void breakOut(Location at) {
        Location middle = at.clone().add(0, 1, 0);
        if (blades != null) {
            SkillProp flying = blades;
            burst = middle;
            flying.move(middle);
            flying.resize(radius() / MODEL_RADIUS);
            flying.play("burst", BURST_TICKS, "gone");
            later(BURST_TICKS, flying::remove);
        }
        SkillModel.ring(look, middle, new Vector(0, 1, 0), "hierophant", 0.6f, (float) radius() * 1.7f, 8);
        SkillModel.scatter(look, middle, caster.getLocation().getDirection(), "hierophant", "tongue", 5, 2, 0.9, 0.8f, 10);
        SkillSound.play(at, "hierophant/burst", 1f, 1.2f);
        show(Telegraph.circle(at, radius()).color(Color.fromRGB(0xFF7A2A)).strike(10));
    }
}
