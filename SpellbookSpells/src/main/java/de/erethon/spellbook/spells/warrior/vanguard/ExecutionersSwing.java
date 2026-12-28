package de.erethon.spellbook.spells.warrior.vanguard;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.SpellData;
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

/**
 * Lifts a great axe over the target and brings it down. Missing health and all Momentum make it heavier. A kill gives
 * part of the Momentum back.
 */
public class ExecutionersSwing extends VanguardBaseSpell {

    private final double range = data.getDouble("range", 4);
    private final int windup = Math.max(4, data.getInt("channelTicks", 14));
    private final double missingHealthMultiplier = data.getDouble("missingHealthMultiplier", 2);
    private final double momentumDamagePerStack = data.getDouble("momentumDamagePerStack", 0.15);
    private final int momentumPerStack = Math.max(1, data.getInt("momentumPerStack", 10));
    private final double mostDamage = data.getDouble("mostDamage", 3);
    private final double mostPlayerDamage = data.getDouble("mostPlayerDamage", 1.8);
    private final int momentumOnKill = data.getInt("momentumOnKill", 50);
    private int momentum;
    private ItemDisplay axe;
    private Telegraph warning;

    public ExecutionersSwing(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = windup + 8;
    }

    @Override
    protected int castTicks() {
        return windup;
    }

    @Override
    protected boolean onPrecast() {
        if (!super.onPrecast()) return false;
        target = aimed(range, 30);
        return target != null || lookForTarget((int) Math.ceil(range));
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        momentum = caster.getEnergy() / momentumPerStack;
        caster.setEnergy(0);
        warning = telegraphCircle(target.getLocation(), 1.4).charge(windup).gather().follow(target).show();
        axe = trackVfx(SkillModel.spawn(look, raised(0), THEME, "axe", new Vector3f(0.4f), lifted(0)));
        SkillSound.play(caster, "vanguard/lift", 1f, momentum >= 6 ? 0.85f : 1f);
        return true;
    }

    private Vector way() {
        Vector way = target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        return way.lengthSquared() < 1.0E-4 ? facing() : way.normalize();
    }

    /** Upright behind the target's head, then it leans back before it falls. */
    private Quaternionf lifted(float done) {
        Vector lean = new Vector(0, 1, 0).subtract(way().multiply(0.2 + 0.7 * done));
        return SkillVfx.projectileRotation(lean);
    }

    private Location raised(float done) {
        Location at = target.getLocation().add(way().multiply(-0.8)).add(0, target.getHeight() + 0.8 + 0.7 * done, 0);
        at.setRotation(0, 0);
        return at;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (axe == null) return;
        if (!target.isValid() || target.isDead() || target.getWorld() != caster.getWorld()) {
            axe.remove();
            axe = null;
            endSpell();
            return;
        }
        float done = Math.min(1, currentTicks / (float) windup);
        if (currentTicks < windup) {
            float size = 1.6f + 1.4f * done + 0.12f * momentum;
            SkillVfx.move(axe, raised(done));
            SkillModel.pose(axe, new Vector3f(), new Vector3f(size), lifted(done), 1);
            return;
        }
        axe.remove();
        axe = null;
        swing();
    }

    private void swing() {
        Vector way = way();
        float heavy = 1 + 0.07f * momentum;
        caster.swingMainHand();
        SkillModel.cut(look, middle(target), way, THEME, "sweep", 4.6f * heavy, 90, 7);
        SkillModel.thrust(look, middle(target).add(0, 1, 0), new Vector(0, -1, 0).add(way.clone().multiply(0.3)), THEME, "axe", 3 * heavy, 6);
        SkillSound.play(caster, "vanguard/swing", 1f, 0.85f);
        if (caster.getLocation().distance(target.getLocation()) > range + 1 + target.getWidth() / 2 || !caster.hasLineOfSight(target)) return;

        double missing = 1 - target.getHealth() / target.getMaxHealth();
        double factor = Math.min(target instanceof Player ? mostPlayerDamage : mostDamage,
                1 + missingHealthMultiplier * missing + momentumDamagePerStack * momentum);
        if (!axeHit(target, factor)) return;
        BossControl.apply(caster, target, 35);
        showHit(target, way, 1.2f * heavy);
        breakGround(target.getLocation(), 6 + momentum, heavy);
        SkillModel.ring(look, target.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, 0.5f, 4f * heavy, 9);
        boolean killed = target.isDead() || target.getHealth() <= 0;
        SkillSound.play(target, killed ? "vanguard/execute" : "vanguard/crush", 1.2f, 1f);
        if (killed) caster.addEnergy(momentumOnKill);
        triggerTraits(target);
    }

    @Override
    protected void cleanup() {
        if (warning != null) warning.close();
        super.cleanup();
    }
}
