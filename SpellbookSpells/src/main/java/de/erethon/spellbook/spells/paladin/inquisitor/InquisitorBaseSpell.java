package de.erethon.spellbook.spells.paladin.inquisitor;

import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.spells.paladin.PaladinBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

public class InquisitorBaseSpell extends PaladinBaseSpell {

    public static final String THEME = "inquisitor";
    public static final int MOST_JUDGEMENT = 3;
    private static final int JUDGEMENT_TICKS = 160;

    protected final EffectData judgementData = Spellbook.getEffectData("Judgement");

    public InquisitorBaseSpell(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
    }

    protected int judgement(LivingEntity target) {
        for (SpellEffect effect : target.getEffects()) {
            if (effect.data == judgementData) return effect.getStacks();
        }
        return 0;
    }

    protected void judge(LivingEntity target, int stacks) {
        judge(caster, target, stacks);
    }

    /** Adds Judgement up to the limit and announces when it is full. */
    public static void judge(LivingEntity caster, LivingEntity target, int stacks) {
        EffectData data = Spellbook.getEffectData("Judgement");
        if (data == null || target.isDead()) return;
        int before = 0;
        for (SpellEffect effect : target.getEffects()) {
            if (effect.data != data) continue;
            before = effect.getStacks();
            // Whoever keeps hitting does not lose what they have built up.
            if (effect.getTicksLeft() < JUDGEMENT_TICKS) effect.setTicksLeft(JUDGEMENT_TICKS);
        }
        HolyFire.light(caster, target, stacks);
        int added = Math.min(stacks, MOST_JUDGEMENT - before);
        if (added <= 0) return;
        target.addEffect(caster, data, JUDGEMENT_TICKS, added);
        JudgementMarks.show(caster, target, data);
        if (before + added < MOST_JUDGEMENT) return;
        SkillLook look = SkillLook.of(caster, InquisitorBaseSpell.class);
        Location above = target.getLocation().add(0, target.getHeight() + 0.5, 0);
        SkillModel.pop(look, above, THEME, "halo", 0.4f, 1.3f, 9);
        SkillSound.play(target, "inquisitor/judged", 0.8f, 1f);
    }

    /** @return how much Judgement was there */
    protected int spendJudgement(LivingEntity target) {
        int stacks = Math.min(MOST_JUDGEMENT, judgement(target));
        if (stacks > 0) target.removeEffect(judgementData);
        return stacks;
    }

    protected boolean spearHit(LivingEntity target, double factor) {
        return hit(target, factor, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL);
    }

    protected boolean lightHit(LivingEntity target, double factor) {
        return hit(target, factor, Attribute.ADVANTAGE_MAGICAL, PDamageType.MAGIC);
    }

    protected void showHit(LivingEntity target, Vector way, float size) {
        showHit(target, way, size, Impact.ofSize(size));
    }

    protected void showHit(LivingEntity target, Vector way, float size, Impact impact) {
        impact(target, way, impact);
        SkillModel.cut(look, middle(target), way, THEME, "flare", size * 1.3f, 0, 6);
        SkillModel.scatter(look, middle(target), way, THEME, "shard", 3, 1.3 * size, 0.6, 0.35f * size, 8);
    }
}
