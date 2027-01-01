package de.erethon.spellbook.spells.warrior.vanguard;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Jumps and breaks the ground. Slabs of rock stay standing around the crater, and Sweeping Cleave sends those in front
 * of it flying.
 */
@Controls({Control.LAUNCH, Control.STUN})
public class WarStomp extends VanguardBaseSpell {

    static final String SEISMIC_TAG = "vanguard.seismic";
    private static final int WINDUP = 20;
    private static final int SEISMIC_TICKS = 60;
    private static final double MOB_JOLT = 0.45;

    private final double shockwaveRadius = data.getDouble("shockwaveRadius", 5);
    private final double shockwaveHeight = data.getDouble("shockwaveHeight", 3);
    private final int playerInterruptTicks = data.getInt("playerInterruptTicks", 4);
    private final int mobStaggerTicks = data.getInt("mobStaggerTicks", 12);
    private final int bossControlPressure = data.getInt("bossControlPressure", 100);
    private final int slabCount = data.getInt("slabs", 6);
    private final int slabTicks = data.getInt("slabTicks", 160);
    private final double slabDamage = data.getDouble("slabDamage", 0.35);
    private final double slabRange = data.getDouble("slabRange", 14);
    private final double slabSpeed = data.getDouble("slabSpeed", 1.3);
    private final EffectData stun = Spellbook.getEffectData("Stun");
    private final List<Slab> slabs = new ArrayList<>();
    private final Set<LivingEntity> shaken = new HashSet<>();
    private Telegraph warning;

    public WarStomp(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = WINDUP + Math.max(SEISMIC_TICKS, slabTicks) + 2;
    }

    @Override
    protected int castTicks() {
        return WINDUP;
    }

    /** Throws the slabs that stand in front of the caster. */
    static int launch(LivingEntity caster, Vector way, double reach, double halfAngle) {
        int launched = 0;
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            if (!(spell instanceof WarStomp stomp)) continue;
            for (Slab slab : stomp.slabs) {
                Vector toward = slab.at.toVector().subtract(caster.getLocation().toVector()).setY(0);
                if (slab.way != null || toward.length() > reach || toward.lengthSquared() > 0.5
                        && Math.toDegrees(toward.angle(way)) > halfAngle) continue;
                slab.launch(way);
                launched++;
            }
        }
        return launched;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        warning = telegraphCircle(caster.getLocation(), shockwaveRadius).volume(TelegraphVolume.ERUPTION).height(shockwaveHeight * 2)
                .charge(WINDUP).follow(caster).show();
        SkillSound.play(caster, "vanguard/roar", 1.4f, 1f);
        SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, (float) shockwaveRadius * 1.6f, 0.8f, 12);
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (warning == null) return;
        if (!caster.isValid() || caster.isDead()) {
            endSpell();
            return;
        }
        // Up and down again just before the ground breaks.
        if (currentTicks == WINDUP - 11 && caster.isOnGround()) caster.setVelocity(caster.getVelocity().setY(0.5));
        if (currentTicks == WINDUP - 2 && !caster.isOnGround()) caster.setVelocity(caster.getVelocity().setY(-0.9));
        if (currentTicks == WINDUP) stomp();
        if (currentTicks == WINDUP + SEISMIC_TICKS) calm();
        slabs.removeIf(Slab::tick);
    }

    private void stomp() {
        Location center = caster.getLocation();
        Location ground = floor(center);
        if (ground != null && center.getY() - ground.getY() < 4) center = ground.clone();
        center.setRotation(0, 0);
        caster.setFallDistance(0);
        caster.swingMainHand();
        float size = (float) shockwaveRadius * 2;
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 1f, size * 1.3f, 12);
        SkillModel.ring(look, center.clone().add(0, 0.9, 0), new Vector(0, 1, 0), THEME, 0.6f, size * 0.8f, 9);
        breakGround(center, 21, 2);
        SkillSound.play(center, "vanguard/quake", 1.8f, 1f);
        for (LivingEntity enemy : enemies(center, shockwaveRadius, shockwaveHeight)) {
            if (!axeHit(enemy, 1)) continue;
            showHit(enemy, new Vector(0, 1, 0), 1.3f);
            if (!BossControl.apply(caster, enemy, bossControlPressure)) {
                enemy.addEffect(caster, stun, enemy instanceof Player ? playerInterruptTicks : mobStaggerTicks, 1);
                // The stun pulls creatures back down, so this is a jolt and not a launch.
                if (!(enemy instanceof Player)) Spellbook.push(caster, enemy, enemy.getVelocity().setY(MOB_JOLT));
            }
            enemy.getTags().add(SEISMIC_TAG);
            shaken.add(enemy);
        }
        if (!shaken.isEmpty()) triggerTraits(shaken);
        for (int i = 0; i < slabCount; i++) {
            double angle = Math.PI * 2 * (i + 0.5) / slabCount;
            Vector out = new Vector(Math.cos(angle), 0, Math.sin(angle));
            Location at = floor(center.clone().add(out.clone().multiply(shockwaveRadius * 0.72)).add(0, 1, 0));
            if (at != null && Math.abs(at.getY() - center.getY()) < 2.5) slabs.add(new Slab(at.clone(), out, i));
        }
    }

    private void calm() {
        shaken.forEach(enemy -> enemy.getTags().remove(SEISMIC_TAG));
        shaken.clear();
    }

    private class Slab {

        private final Location at;
        private final ItemDisplay display;
        private final Quaternionf standing;
        private final int raised = currentTicks;
        private Vector way;
        private double left = slabRange;
        private int thrown;

        Slab(Location at, Vector out, int index) {
            this.at = at;
            at.setRotation(0, 0);
            // They lean away from the crater.
            standing = SkillVfx.projectileRotation(new Vector(0, 1, 0).add(out.clone().multiply(0.45)));
            display = trackVfx(SkillModel.spawn(look, at.clone().add(0, -1.2, 0), THEME, "rock_" + index % 3, new Vector3f(1.8f), standing));
        }

        void launch(Vector direction) {
            way = direction.clone();
            thrown = currentTicks;
            at.add(0, 0.9, 0);
            SkillModel.ring(look, at, way, THEME, 0.5f, 2.6f, 7);
        }

        /** @return true once it is gone */
        boolean tick() {
            int age = currentTicks - raised;
            if (way == null) {
                if (age >= slabTicks - 12) {
                    display.remove();
                    breakGround(at, 3, 0.7f);
                    return true;
                }
                if (age <= 5) SkillVfx.move(display, at.clone().add(0, -1.2 + 1.9 * Math.min(1, age / 4.0), 0));
                return false;
            }
            Vector before = at.toVector();
            at.add(way.clone().multiply(slabSpeed));
            left -= slabSpeed;
            SkillVfx.move(display, at);
            SkillModel.pose(display, new Vector3f(), new Vector3f(1.7f), new Quaternionf(standing).rotateLocalX((currentTicks - thrown) * 0.5f), 1);
            for (LivingEntity enemy : enemies(at, 1.6, 2)) {
                if (enemy.getBoundingBox().expand(0.7).rayTrace(before, way, slabSpeed) == null && !enemy.getBoundingBox().expand(0.7).contains(before)) continue;
                if (axeHit(enemy, slabDamage)) {
                    showHit(enemy, way, 1.3f);
                    if (!BossControl.apply(caster, enemy, 15)) Spellbook.push(caster, enemy, way.clone().multiply(enemy instanceof Player ? 0.4 : 0.7).setY(0.25));
                }
                return shatter();
            }
            return (left <= 0 || !at.getBlock().isPassable()) && shatter();
        }

        private boolean shatter() {
            display.remove();
            breakGround(at, 6, 1);
            SkillSound.play(at, "vanguard/rock", 1f, 1f);
            return true;
        }
    }

    @Override
    protected void cleanup() {
        if (warning != null) warning.close();
        calm();
        super.cleanup();
    }
}
