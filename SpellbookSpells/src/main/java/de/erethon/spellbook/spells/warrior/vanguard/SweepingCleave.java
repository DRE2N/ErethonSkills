package de.erethon.spellbook.spells.warrior.vanguard;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;

/** A wide swing that throws everyone in front aside. It hits shaken enemies harder and launches slabs of Groundbreaker. */
@Controls(Control.KNOCKBACK)
public class SweepingCleave extends VanguardBaseSpell {

    private static final int DELAY = 4;

    private final double coneRange = data.getDouble("coneRange", 5);
    private final double coneAngle = data.getDouble("coneAngle", 130);
    private final double coneHeight = data.getDouble("coneHeight", 3);
    private final double minKnockback = data.getDouble("minKnockback", 0.6);
    private final double maxKnockback = data.getDouble("maxKnockback", 1.1);
    private final double aftershockMultiplier = data.getDouble("aftershockMultiplier", 1.4);
    private Vector way;

    public SweepingCleave(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = DELAY + 1;
    }

    @Override
    protected int castTicks() {
        return DELAY;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        way = facing();
        telegraphCone(caster.getLocation(), coneRange, coneAngle, way).volume(TelegraphVolume.SLASH).charge(DELAY).show();
        SkillSound.play(caster, "vanguard/draw", 0.8f, 0.85f);
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (way != null && currentTicks == DELAY) swing();
    }

    private void swing() {
        if (!caster.isValid() || caster.isDead()) return;
        Location from = caster.getLocation();
        caster.swingMainHand();
        SkillModel.cut(look, middle(caster).add(way.clone().multiply(1.4)), way, THEME, "sweep", (float) coneRange * 1.7f, 8, 8);
        SkillSound.play(caster, "vanguard/swing", 1.1f, 1f);
        if (WarStomp.launch(caster, way, coneRange + 1.5, coneAngle / 2) > 0) {
            SkillSound.play(caster, "vanguard/slam", 1.2f, 0.85f);
        }
        Vector side = new Vector(-way.getZ(), 0, way.getX());
        Set<LivingEntity> struck = new HashSet<>();
        for (LivingEntity enemy : enemies(from, coneRange, coneHeight)) {
            Vector toward = enemy.getLocation().toVector().subtract(from.toVector()).setY(0);
            if (toward.length() > 0.8 && Math.toDegrees(toward.angle(way)) > coneAngle / 2) continue;
            boolean shaken = enemy.getTags().remove(WarStomp.SEISMIC_TAG);
            if (!axeHit(enemy, shaken ? aftershockMultiplier : 1)) continue;
            struck.add(enemy);
            Vector aside = side.clone().multiply(toward.dot(side) >= 0 ? 1 : -1);
            showHit(enemy, aside, shaken ? 1.7f : 1.1f);
            if (shaken) breakGround(enemy.getLocation(), 6, 1);
            if (BossControl.apply(caster, enemy, 20)) continue;
            double strength = Spellbook.getGrowingValue(data, caster, enemy, Attribute.ADVANTAGE_PHYSICAL, minKnockback, maxKnockback, "knockbackStrength");
            if (enemy instanceof Player) strength *= 0.7;
            Spellbook.push(caster, enemy, aside.add(way.clone().multiply(0.35)).normalize().multiply(strength).setY(0.25));
        }
        if (struck.isEmpty()) return;
        SkillSound.play(struck.iterator().next(), "vanguard/hit", 1.1f, 0.9f);
        triggerTraits(struck);
    }

    @Override
    protected void addSpellPlaceholders() {
        double strength = Spellbook.getGrowingValue(data, caster, null, Attribute.ADVANTAGE_PHYSICAL, minKnockback, maxKnockback, "knockbackStrength");
        spellAddedPlaceholders.add(Component.text(Math.round(strength * 100) / 100.0, VALUE_COLOR));
        placeholderNames.add("knockbackStrength");
    }
}
