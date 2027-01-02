package de.erethon.spellbook.spells.warrior.vanguard;

import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import org.bukkit.entity.ItemDisplay;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.warrior.HeldBlade;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * A heavy step into an overhead blow. Whoever hides behind a block, Stability or Resistance loses it, is stunned and off
 * balance, everyone else is slowed. If it hits nobody the axe sits in the ground, and the next skill rips it out.
 */
@Controls({Control.SLOW, Control.STUN})
public class ShieldBreaker extends VanguardBaseSpell {

    private static final int GUARD_TICKS = 8;

    private final double range = data.getDouble("range", 4.5);
    private final double halfWidth = data.getDouble("halfWidth", 1);
    private final int windupTicks = Math.max(3, data.getInt("windupTicks", 9));
    private final int stunTicks = data.getInt("stunTicks", 40);
    private final int playerStunTicks = data.getInt("playerStunTicks", 16);
    private final int shieldDownTicks = data.getInt("shieldDownTicks", 100);
    private final int slowDuration = data.getInt("slowDuration", 4) * 20;
    private final EffectData stability = Spellbook.getEffectData("Stability");
    private final EffectData resistance = Spellbook.getEffectData("Resistance");
    private final EffectData stun = Spellbook.getEffectData("Stun");
    private final EffectData slow = Spellbook.getEffectData("Slow");
    private final double stepSpeed = data.getDouble("stepSpeed", 0.5);
    private final int stuckTicks = data.getInt("stuckTicks", 30);
    private Vector way;
    private HeldBlade axe;
    private Telegraph warning;

    public ShieldBreaker(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = windupTicks + 5;
    }

    @Override
    protected int castTicks() {
        return windupTicks;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        pullAxe();
        way = helped(facing(), range);
        warning = telegraphLane(caster.getLocation(), way, range, halfWidth * 2).charge(windupTicks).show();
        SkillSound.play(caster, "vanguard/lift", 0.8f, 1.25f);
        if (caster.isOnGround()) {
            boolean stays = caster instanceof Player player && player.isSneaking();
            caster.setVelocity(way.clone().multiply(stays ? 0 : stepSpeed).setY(0.22));
        }
        // Up with the press, a little to the side of the view.
        axe = trackVfx(new HeldBlade(look, shoulder(), HeldWeapon.of(caster), THEME, "axe", 1.2, lifted(0.3), Math.PI / 2));
        HeldBlade rising = axe;
        after(1, () -> rising.pose(new Vector(0, 0.35, 0), 1.6, lifted(0.9), Math.PI / 2, Math.max(1, windupTicks - 3)));
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (way == null) return;
        if (currentTicks < windupTicks) axe.move(shoulder());
        if (currentTicks == windupTicks - 1) axe.pose(way.clone().multiply(1.1).add(new Vector(0, -0.2, 0)), 1.8, way.clone().setY(-1.1), Math.PI / 2, 2);
        if (currentTicks == windupTicks) strike();
    }

    private Location shoulder() {
        Location at = caster.getLocation().add(-way.getZ() * 0.55, caster.getHeight() * 0.85, way.getX() * 0.55).add(way.clone().multiply(0.35));
        at.setRotation(0, 0);
        return at;
    }

    /** From straight up to behind the head. */
    private Vector lifted(double back) {
        return new Vector(0, 1, 0).subtract(way.clone().multiply(0.7 * back));
    }

    private void strike() {
        if (!caster.isValid() || caster.isDead()) return;
        Location from = caster.getLocation();
        Location front = from.clone().add(way.clone().multiply(range * 0.55));
        caster.swingMainHand();
        SkillModel.cut(look, front.clone().add(0, 1.2, 0), way, THEME, "sweep", 4.6f, (float) Math.PI / 2, 7);
        splitGround(floor(from.clone().add(way.clone().multiply(1.1))), way, range * 0.75, 0.45, 3, 22);
        boolean struck = false;
        SkillSound.play(front, "vanguard/slam", 1f, 1.15f);
        for (LivingEntity enemy : enemies(from.clone().add(way.clone().multiply(range / 2)), range / 2 + 1, 2.5)) {
            Vector offset = enemy.getLocation().toVector().subtract(from.toVector()).setY(0);
            double forward = offset.dot(way);
            double side = offset.clone().subtract(way.clone().multiply(forward)).length();
            double reach = enemy.getWidth() / 2;
            if (forward < -reach || forward > range + reach || side > halfWidth + reach) continue;
            struck = true;
            boolean opened = open(enemy);
            if (!axeHit(enemy, 1) && !opened) continue;
            boolean boss = BossControl.apply(caster, enemy, opened ? 50 : 25);
            showHit(enemy, way, opened ? 1.7f : 1.1f, opened ? Impact.HUGE : Impact.HEAVY);
            if (!opened) {
                enemy.addEffect(caster, slow, slowDuration, 1);
                SkillSound.play(enemy, "vanguard/hit", 1f, 0.95f);
                continue;
            }
            if (!boss) enemy.addEffect(caster, stun, enemy instanceof Player ? playerStunTicks : stunTicks, 1);
            openings().throwOff(caster, enemy);
            brokenGuard(enemy);
            SkillModel.ring(look, middle(enemy), way, THEME, 0.4f, 3.6f, 9);
            SkillSound.play(enemy, "vanguard/shatter", 1.5f, 1f);
        }
        if (struck) after(3, axe::remove);
        else {
            axe.remove();
            stickAxe(floor(front), way, stuckTicks);
        }
    }

    private void brokenGuard(LivingEntity enemy) {
        // A shield of light right in front of the body, looking at the axe. Its halves slide apart.
        Location at = middle(enemy).subtract(way.clone().multiply(0.3 + enemy.getWidth() / 2));
        float size = 1.9f * (float) Math.clamp(enemy.getWidth() / 0.6, 0.9, 2.2);
        Quaternionf rotation = SkillVfx.projectileRotation(way.clone().multiply(-1));
        for (int side : new int[]{1, -1}) {
            ItemDisplay half = SkillModel.spawn(look, at, THEME, side > 0 ? "guard_left" : "guard_right", new Vector3f(size), rotation);
            Vector3f aside = rotation.transform(new Vector3f(0.1f, -0.1f, side * 0.42f)).mul(size);
            Quaternionf tilted = new Quaternionf(rotation).rotateX(side * 0.5f);
            // It stands for two ticks, so that everybody sees what breaks.
            after(2, () -> SkillModel.pose(half, aside, new Vector3f(size), tilted, 3));
            after(GUARD_TICKS - 3, () -> SkillModel.pose(half, new Vector3f(aside).mul(1.3f), new Vector3f(size * 0.9f, 0.01f, size * 0.9f), tilted, 3));
            SkillVfx.removeAfter(half, GUARD_TICKS + 1);
        }
    }

    /** @return whether there was a guard to break */
    private boolean open(LivingEntity enemy) {
        boolean opened = false;
        for (EffectData guard : new EffectData[]{stability, resistance}) {
            if (guard == null || !enemy.hasEffect(guard)) continue;
            enemy.removeEffect(guard);
            opened = true;
        }
        if (enemy instanceof Player player && hasGuardUp(player)) {
            lowerGuard(player, shieldDownTicks);
            opened = true;
        }
        return opened;
    }

    @Override
    protected void cleanup() {
        if (warning != null) warning.close();
        super.cleanup();
    }
}
