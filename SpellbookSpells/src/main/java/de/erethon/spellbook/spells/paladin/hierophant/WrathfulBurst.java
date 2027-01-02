package de.erethon.spellbook.spells.paladin.hierophant;

import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.SkillField;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Location;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;


import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Draws enemies in for a moment, then fire breaks out around the caster and throws them back. Right after the chain it
 * throws them up. Kindled it hits harder and leaves a burning ring, and whoever gets into it loses their balance.
 */
@Controls({Control.KNOCKBACK, Control.LAUNCH})
public class WrathfulBurst extends HierophantBaseSpell {

    /** At how many places of the ring shots catch fire. */
    private static final int FLAMES = 14;

    private final double radius = data.getDouble("radius", 4.5);
    private final int delay = Math.max(2, data.getInt("delayTicks", 7));
    private final double push = data.getDouble("push", 0.7);
    private final double kindledDamage = data.getDouble("kindledDamage", 1.35);
    private final int ringTicks = data.getInt("ringTicks", 80);
    private final double ringDamage = data.getDouble("ringDamage", 0.2);
    private final double ringWidth = data.getDouble("ringWidth", 1.6);
    private final double draw = data.getDouble("draw", 0.35);
    private final double lift = data.getDouble("lift", 0.8);
    private final int chainTicks = data.getInt("chainTicks", 50);
    private final Set<LivingEntity> scorched = new HashSet<>();
    private final List<Location> flames = new ArrayList<>();
    private SkillField fire;
    private Location center;
    private Telegraph ground;


    public WrathfulBurst(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = delay + 14;
    }

    @Override
    protected int castTicks() {
        return delay;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        useKindled();
        if (kindled) keepAliveTicks = delay + ringTicks;
        telegraphCircle(caster.getLocation(), radius).charge(delay).gather().follow(caster).show();
        SkillModel.ring(look, caster.getLocation().add(0, 0.6, 0), new Vector(0, 1, 0), THEME, (float) radius * 1.6f, 0.6f, delay);
        SkillSound.play(caster, "hierophant/gather", 1f, kindled ? 0.85f : 1f);
        for (LivingEntity enemy : enemies(caster.getLocation(), radius + 1, 3)) {
            Vector way = caster.getLocation().toVector().subtract(enemy.getLocation().toVector()).setY(0);
            double distance = way.length();
            if (distance < 1.5 || openings().isAirborne(enemy) || BossControl.apply(caster, enemy, 5)) continue;
            Spellbook.push(caster, enemy, way.multiply(1 / distance).multiply(enemy instanceof Player ? draw * 0.6 : draw).setY(0.05));
        }
        return true;
    }

    @Override
    protected boolean catchesFire() {
        return currentTicks <= delay;
    }

    @Override
    protected void ignite() {
        super.ignite();
        keepAliveTicks = delay + ringTicks;
        if (center != null) leaveRing();
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (currentTicks == delay) burst();
        if (center == null || !kindled || currentTicks <= delay) return;

        if ((currentTicks - delay) % 10 != 0) return;
        for (LivingEntity enemy : enemies(center, radius + ringWidth / 2, 2.5)) {
            double distance = enemy.getLocation().toVector().subtract(center.toVector()).setY(0).length();
            // Only the ring burns. Its middle is a safe place, also for enemies.
            if (distance < radius - ringWidth || !lightHit(enemy, ringDamage)) continue;
            burn(enemy);
            if (scorched.add(enemy)) openings().throwOff(caster, enemy);
        }
    }

    private void burst() {
        if (!caster.isValid() || caster.isDead()) return;
        center = level(caster.getLocation());
        boolean up = linked(ChainOfPurification.class, chainTicks);
        // Two flat sweeps against each other, low enough to look over.
        float wide = (float) radius * 2;
        SkillModel.whirl(look, center.clone().add(0, 0.35, 0), THEME, "sweep", 1.2f, wide, 2.4f, 8);
        SkillModel.whirl(look, center.clone().add(0, 0.6, 0), THEME, "sweep", 0.8f, wide * 0.8f, -2.4f, 7);
        SkillModel.scatter(look, center.clone().add(0, 0.4, 0), new Vector(0, 1, 0), THEME, "tongue", kindled ? 9 : 5, 2.2, 1.3, 1.1f, 10);
        SkillSound.play(center, kindled ? "hierophant/burst_kindled" : "hierophant/burst", 1.3f, 1f);
        Set<LivingEntity> struck = new HashSet<>();
        for (LivingEntity enemy : enemies(center, radius, 3)) {
            if (!lightHit(enemy, kindled ? kindledDamage : 1)) continue;
            struck.add(enemy);
            Vector out = enemy.getLocation().toVector().subtract(center.toVector()).setY(0);
            if (out.lengthSquared() < 0.01) out = facing();
            out.normalize();
            if (kindled) burn(enemy);
            if (!BossControl.apply(caster, enemy, kindled ? 25 : 15)) {
                double share = enemy instanceof Player ? 0.7 : 1;
                if (up) {
                    if (Spellbook.push(caster, enemy, out.clone().multiply(0.08).setY(lift * share))) openings().launched(caster, enemy);
                } else {
                    Spellbook.push(caster, enemy, out.clone().multiply(push * share).setY(0.32));
                }
            }
            showHit(enemy, out, 1.1f, kindled ? Impact.HEAVY : Impact.MEDIUM);
        }
        if (!struck.isEmpty()) triggerTraits(struck);
        if (kindled) leaveRing();
    }

    private void leaveRing() {
        ground = telegraphCircle(center, radius + ringWidth / 2).inner(radius - ringWidth).volume(TelegraphVolume.CURTAIN)
                .color(FIRE, FIRE_CORE).lasting(ringTicks).show();
        for (int i = 0; i < FLAMES; i++) {
            double angle = Math.PI * 2 * i / FLAMES;
            flames.add(level(center.clone().add(Math.cos(angle) * radius, 0.5, Math.sin(angle) * radius)).add(0, 0.8, 0));
        }
        fire = lightsShots(() -> flames);
    }

    @Override
    protected void cleanup() {
        if (fire != null) fire.close();
        if (ground != null) ground.close();
        super.cleanup();
    }
}
