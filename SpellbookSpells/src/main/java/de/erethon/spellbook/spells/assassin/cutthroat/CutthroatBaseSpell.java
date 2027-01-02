package de.erethon.spellbook.spells.assassin.cutthroat;

import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.effects.BleedingEffect;
import de.erethon.spellbook.spells.assassin.AssassinBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/** Wounds are the Bleeding effect. Everyone's wounds count. */
public class CutthroatBaseSpell extends AssassinBaseSpell {

    public static final String THEME = "cutthroat";

    private final EffectData wound = Spellbook.getEffectData("Bleeding");

    public CutthroatBaseSpell(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
    }

    protected int wounds(LivingEntity target) {
        int count = 0;
        for (SpellEffect effect : target.getEffects()) {
            if (effect.data == wound) count += effect.getStacks();
        }
        return count;
    }

    protected void wound(LivingEntity target, int ticks, int count) {
        target.addEffect(caster, wound, ticks, count);
        SkillModel.scatter(look, middle(target), null, THEME, "shard", 3 + 2 * count, 1.1, 1, 0.4f, 9);
    }

    /** @return the damage that the oldest wounds would still do, at most this many of them */
    protected double woundDamage(LivingEntity target, int most) {
        double damage = 0;
        for (SpellEffect effect : target.getEffects()) {
            if (most <= 0) break;
            if (!(effect instanceof BleedingEffect bleeding) || effect.data != wound) continue;
            damage += bleeding.remainingDamage(most);
            most -= effect.getStacks();
        }
        return damage;
    }

    protected void closeWounds(LivingEntity target, int most) {
        for (SpellEffect effect : target.getEffects()) {
            if (most <= 0) break;
            if (!(effect instanceof BleedingEffect bleeding) || effect.data != wound) continue;
            int open = effect.getStacks();
            bleeding.close(most);
            most -= open;
        }
        if (wounds(target) == 0) closeWounds(target);
    }

    protected void closeWounds(LivingEntity target) {
        target.removeEffect(wound);
    }

    protected void showHit(LivingEntity target, Vector direction, float scale) {
        showHit(target, direction, scale, Impact.ofSize(scale));
    }

    protected void showHit(LivingEntity target, Vector direction, float scale, Impact impact) {
        impact(target, direction, impact);
        Location at = middle(target);
        SkillModel.ring(look, at, direction, THEME, 0.2f, 1.3f * scale, 7);
        SkillModel.scatter(look, at, direction, THEME, "shard", (int) (6 * scale), 1.8 * scale, 0.55, 0.45f, 8);
        SkillSound.play(at, "cutthroat/hit", 0.9f, 1.1f - 0.1f * scale);
    }
}
