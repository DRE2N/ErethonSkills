package de.erethon.spellbook.spells.warrior.vanguard;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

import java.util.Comparator;

/** A thrust into the direction the caster looks in. The first enemy it reaches bleeds, much longer when they are weak. */
public class Impale extends VanguardBaseSpell {

    private final double range = data.getDouble("range", 4.5);
    private final double halfAngle = data.getDouble("halfAngle", 28);
    private final double healthThreshold = data.getDouble("healthThreshold", 0.4);
    private final int minBleedDuration = data.getInt("minBleedDuration", 4) * 20;
    private final int maxBleedDuration = data.getInt("maxBleedDuration", 8) * 20;
    private final int minBleedStacks = data.getInt("minBleedStacks", 2);
    private final int maxBleedStacks = data.getInt("maxBleedStacks", 4);
    private final int windupTicks = Math.max(2, data.getInt("windupTicks", 7));
    private final EffectData bleeding = Spellbook.getEffectData("Bleeding");
    private Vector way;
    private Telegraph warning;

    public Impale(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = windupTicks + 1;
    }

    @Override
    protected int castTicks() {
        return windupTicks;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        way = facing();
        warning = telegraphCone(caster.getLocation(), range, halfAngle * 2, way).charge(windupTicks).show();
        SkillSound.play(caster, "vanguard/draw", 0.9f, 1f);
        // A short step back, then the whole body goes into it.
        if (caster.isOnGround()) caster.setVelocity(way.clone().multiply(-0.16));
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (way != null && currentTicks == windupTicks) thrust();
    }

    private void thrust() {
        if (!caster.isValid() || caster.isDead()) return;
        Location from = middle(caster).add(0, 0.2, 0);
        caster.swingMainHand();
        if (caster.isOnGround() && !caster.isSneaking()) caster.setVelocity(way.clone().multiply(0.45));
        SkillModel.thrust(look, from.clone().add(way.clone().multiply(range * 0.55)), way, THEME, "axe", (float) range * 0.75f, 6);
        SkillModel.flash(look, from.clone().add(way), from.toVector().add(way.clone().multiply(range)), THEME, "beam_glow", 0.9f, 7);
        LivingEntity enemy = enemies(caster.getLocation(), range, 2.5).stream().filter(this::isAhead)
                .min(Comparator.comparingDouble(entity -> entity.getLocation().distanceSquared(caster.getLocation()))).orElse(null);
        if (enemy == null || !axeHit(enemy, 1)) {
            SkillSound.play(caster, "vanguard/swing", 0.8f, 1.2f);
            return;
        }
        BossControl.apply(caster, enemy, 45);
        boolean weak = enemy.getHealth() / enemy.getMaxHealth() <= healthThreshold;
        int duration = (int) Spellbook.getRangedValue(data, caster, enemy, Attribute.ADVANTAGE_PHYSICAL, minBleedDuration, maxBleedDuration, "bleedDuration");
        int stacks = (int) Spellbook.getRangedValue(data, caster, enemy, Attribute.ADVANTAGE_PHYSICAL, minBleedStacks, maxBleedStacks, "bleedStacks");
        enemy.addEffect(caster, bleeding, weak ? duration * 2 : duration, stacks);
        showHit(enemy, way, weak ? 1.8f : 1.2f);
        if (weak) SkillModel.ring(look, middle(enemy), way, THEME, 0.4f, 3f, 8);
        SkillSound.play(enemy, weak ? "vanguard/crush" : "vanguard/hit", 1f, 1f);
        triggerTraits(enemy);
    }

    private boolean isAhead(LivingEntity enemy) {
        Vector toward = enemy.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        double distance = toward.length();
        return distance < 0.8 || Math.toDegrees(toward.angle(way) - Math.atan2(enemy.getWidth() / 2, distance)) <= halfAngle;
    }

    @Override
    protected void cleanup() {
        if (warning != null) warning.close();
        super.cleanup();
    }

    @Override
    protected void addSpellPlaceholders() {
        double duration = Spellbook.getRangedValue(data, caster, Attribute.ADVANTAGE_PHYSICAL, minBleedDuration, maxBleedDuration, "bleedDuration") / 20.0;
        double stacks = Spellbook.getRangedValue(data, caster, Attribute.ADVANTAGE_PHYSICAL, minBleedStacks, maxBleedStacks, "bleedStacks");
        spellAddedPlaceholders.add(Component.text(Math.round(duration * 10.0) / 10.0, VALUE_COLOR));
        placeholderNames.add("bleedDuration");
        spellAddedPlaceholders.add(Component.text((int) stacks, VALUE_COLOR));
        placeholderNames.add("bleedStacks");
    }
}
