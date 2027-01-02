package de.erethon.spellbook.spells.paladin.inquisitor;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/** A flat sign above the head that faces every viewer: one stroke for each Judgement, and a beating sun around all of them. */
final class JudgementMarks extends BukkitRunnable {

    private static final Map<LivingEntity, JudgementMarks> SHOWN = new WeakHashMap<>();
    private static final int SETTLE_TICKS = 5;
    private static final int BEAT_TICKS = 10;

    private final LivingEntity bearer;
    private final SkillLook look;
    private final EffectData judgement;
    private final float size;
    private ItemDisplay sign;
    private int shown;
    private int age;

    private JudgementMarks(LivingEntity caster, LivingEntity bearer, EffectData judgement) {
        this.bearer = bearer;
        this.judgement = judgement;
        look = SkillLook.of(caster, InquisitorBaseSpell.class);
        size = (float) Math.clamp(0.7 + bearer.getWidth() * 0.35, 0.85, 2);
    }

    static void show(LivingEntity caster, LivingEntity bearer, EffectData judgement) {
        if (SHOWN.containsKey(bearer)) return;
        JudgementMarks marks = new JudgementMarks(caster, bearer, judgement);
        SHOWN.put(bearer, marks);
        marks.runTaskTimer(Spellbook.getInstance().getImplementer(), 0, 1);
    }

    @Override
    public void run() {
        int count = bearer.isValid() && !bearer.isDead() ? count() : 0;
        Location above = bearer.getLocation().add(0, bearer.getHeight() + 0.35 + size / 2, 0);
        above.setRotation(0, 0);
        if (count == 0) {
            if (sign != null) {
                sign.remove();
                SkillModel.scatter(look, above, new Vector(0, -1, 0), InquisitorBaseSpell.THEME, "shard", shown, 0.9, 0.5, 0.35f, 7);
            }
            SHOWN.remove(bearer);
            cancel();
            return;
        }
        boolean full = count >= InquisitorBaseSpell.MOST_JUDGEMENT;
        if (sign == null) {
            sign = SkillModel.spawn(look, above, InquisitorBaseSpell.THEME, "judgement_" + count, size * 1.6f);
            sign.setBillboard(Display.Billboard.CENTER);
            shown = count;
            age = 0;
        } else if (count != shown) {
            sign.setItemStack(SkillModel.item(InquisitorBaseSpell.THEME, "judgement_" + count));
            grow(1.6f, 1);
            shown = count;
            age = 0;
        }
        age++;
        // It jumps out with every new stroke, then only the full one keeps beating.
        if (age == 2) grow(full ? 1.3f : 1, SETTLE_TICKS);
        else if (full && age > SETTLE_TICKS && age % BEAT_TICKS == 0) grow(age / BEAT_TICKS % 2 == 0 ? 1.3f : 1.5f, BEAT_TICKS);
        SkillVfx.move(sign, above);
    }

    private void grow(float factor, int ticks) {
        SkillModel.pose(sign, new Vector3f(), new Vector3f(size * factor), new Quaternionf(), ticks);
    }

    private int count() {
        for (SpellEffect effect : bearer.getEffects()) {
            if (effect.data == judgement) return Math.min(InquisitorBaseSpell.MOST_JUDGEMENT, effect.getStacks());
        }
        return 0;
    }
}
