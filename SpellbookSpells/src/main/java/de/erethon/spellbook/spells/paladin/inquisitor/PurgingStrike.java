package de.erethon.spellbook.spells.paladin.inquisitor;

import de.erethon.spellbook.spells.SpellbookBaseSpell;
import de.erethon.spellbook.spells.paladin.OwnWeapon;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

/**
 * Hooks an enemy with the spear, pulls them close and tears off one good effect, which flies to the caster as a broken seal. Whoever is stopped
 * while using a skill takes more damage, gets full Judgement and Weakness, is off balance and turned away.
 */
@Controls({Control.STUN, Control.INTERRUPT, Control.PULL})
public class PurgingStrike extends InquisitorBaseSpell {

    private static final int HOOK_TICKS = 9;
    private static final int STRIKE = 2;
    private static final int LIGHT_TICKS = 9;
    private static final double CLOSE = 2;
    private static final float LENGTH = 2.4f;
    private static final double AT_HAND = 0.9;

    private final double range = data.getDouble("range", 4.5);
    private final double pull = data.getDouble("pull", 0.55);
    private final double lightHealing = data.getDouble("lightHealing", 8);
    private final long stoppedSeconds = data.getLong("stoppedSeconds", 7);
    private final double stoppedDamage = data.getDouble("stoppedDamage", 1.6);
    private final int weaknessTicks = data.getInt("weaknessTicks", 60);
    private final EffectData stun = Spellbook.getEffectData("Stun");
    private OwnWeapon spear;
    private double reach;
    /** The torn off effect. */
    private ItemDisplay seal;
    private Location torn;
    private Location trail;
    private int tornAt;

    public PurgingStrike(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = STRIKE + LIGHT_TICKS + 6;
    }

    @Override
    protected boolean onPrecast() {
        if (!super.onPrecast()) return false;
        target = aimedStep(range, 35);
        return target != null || lookForTarget((int) Math.ceil(range)) && Spellbook.canAttack(caster, target);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        caster.swingMainHand();
        reach = Math.clamp(middle(target).distance(middle(caster)), 2, range + 1);
        spear = OwnWeapon.blade(look, caster, middle(caster).add(way().multiply(AT_HAND)), way(), THEME, LENGTH);
        trackVfx(spear.display());
        SkillSound.play(caster, "inquisitor/purge", 1f, 1f);
        return true;
    }

    private Vector way() {
        Vector way = middle(target).subtract(middle(caster)).toVector();
        return way.lengthSquared() < 0.01 ? caster.getLocation().getDirection() : way.normalize();
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (spear == null) return;
        if (currentTicks < HOOK_TICKS) moveSpear();
        else if (currentTicks == HOOK_TICKS) spear.remove();
        if (currentTicks == STRIKE) strike();
        if (seal != null) fly();
        else if (currentTicks > HOOK_TICKS) endSpell();
    }

    /** Out to the enemy until the blow, then back with them. */
    private void moveSpear() {
        if (!target.isValid() || target.getWorld() != caster.getWorld()) return;
        Vector way = way();
        double out = currentTicks <= STRIKE ? currentTicks / (double) STRIKE : 1 - (currentTicks - STRIKE) / (double) (HOOK_TICKS - STRIKE);
        spear.move(middle(caster).add(way.clone().multiply(AT_HAND + Math.max(0, reach - LENGTH / 2 - AT_HAND) * out)));
        spear.pose(new Vector3f(), way, 0, LENGTH, 1);
    }

    private void strike() {
        // Who got away in these two ticks was fast enough.
        if (!target.isValid() || target.isDead() || target.getWorld() != caster.getWorld()
                || middle(target).distance(caster.getEyeLocation()) - target.getWidth() / 2 > range + 1.5) return;
        Vector way = way();
        if (!spearHit(target, isUsingSkill(target) ? stoppedDamage : 1)) return;

        // A hooked cut around them that goes back towards the caster.
        SkillModel.cut(look, middle(target).add(way.clone().multiply(0.5)), way.clone().multiply(-1), THEME, "slash", 2.6f, 1.1f, 7);
        SkillModel.flash(look, middle(caster), middle(target).toVector(), THEME, "beam_twist", 0.3f, 7);
        boolean stopped = breakCasts(target);
        judge(target, stopped ? MOST_JUDGEMENT : 1);
        showHit(target, way, stopped ? 1.6f : 1.2f, stopped ? Impact.HEAVY : Impact.MEDIUM);
        boolean boss = BossControl.apply(caster, target, stopped ? 60 : 35);
        if (!boss) drag(way);
        if (stopped) {
            openings().throwOff(caster, target);
            if (weaknessTicks > 0) target.addEffect(caster, Spellbook.getEffectData("Weakness"), weaknessTicks, 1);
            if (!boss && !(target instanceof Player)) {
                Location turned = target.getLocation();
                target.setRotation(turned.getYaw() + 180, 0);
            }
            hasten(caster, data, stoppedSeconds * 1000);
            SkillModel.ring(look, middle(target), way, THEME, 0.4f, 2.8f, 8);
            SkillSound.play(target, "inquisitor/silenced", 1.1f, 1f);
        }
        if (!boss && stun != null) target.addEffect(caster, stun, target instanceof Player ? 4 : 12, 1);
        boolean purged = purge();
        if (stopped || purged) {
            torn = target.getLocation().add(0, target.getHeight() * 0.9, 0);
            tornAt = currentTicks;
            seal = trackVfx(SkillModel.spawn(look, torn, THEME, "reticle_full", new Vector3f(1.1f), SkillVfx.projectileRotation(way)));
            keepAliveTicks = currentTicks + LIGHT_TICKS + 2;
        }
        triggerTraits(target);
    }

    private static boolean isUsingSkill(LivingEntity one) {
        for (SpellbookSpell spell : one.getActiveSpells()) {
            if (spell instanceof SpellbookBaseSpell cast ? cast.isCasting() : spell.isChanneling) return true;
        }
        return false;
    }

    private void drag(Vector way) {
        double gap = target.getLocation().distance(caster.getLocation()) - target.getWidth() / 2 - CLOSE;
        if (gap < 0.3 || openings().isAirborne(target)) return;
        Spellbook.push(caster, target, way.clone().setY(0).normalize().multiply(-Math.min(pull, gap * 0.45)).setY(0.12));
    }

    private boolean purge() {
        for (SpellEffect effect : target.getEffects()) {
            if (effect.data == null || !effect.data.isPositive()) continue;
            target.removeEffect(effect.data);
            SkillModel.scatter(look, middle(target), new Vector(0, 1, 0), THEME, "shard", 4, 1.3, 0.8, 0.3f, 8);
            return true;
        }
        return false;
    }

    private void fly() {
        double done = Math.min(1, (currentTicks - tornAt) / (double) LIGHT_TICKS);
        Location chest = middle(caster);
        if (chest.getWorld() != torn.getWorld()) {
            endSpell();
            return;
        }
        Vector way = chest.toVector().subtract(torn.toVector());
        Location at = torn.clone().add(way.clone().multiply(done * done)).add(way.clone().setY(0).crossProduct(new Vector(0, 1, 0)).multiply(Math.sin(done * Math.PI) * 0.3)); // Around the view of the caster
        if (trail != null) SkillModel.flash(look, trail, at.toVector(), THEME, "beam_twist", 0.3f, 5);
        trail = at;
        SkillVfx.move(seal, at);
        if (way.lengthSquared() > 0.01) {
            // It breaks up on its way.
            SkillModel.pose(seal, new Vector3f(), new Vector3f((float) (1.1 - 0.7 * done)), SkillVfx.projectileRotation(way).rotateX((float) done * 2.5f), 1);
        }
        if ((currentTicks - tornAt) % 3 == 1) SkillModel.scatter(look, at, null, THEME, "shard", 1, 0.5, 1, 0.3f, 6);
        if (done < 1) return;
        seal.remove();
        seal = null;
        double healing = Math.min(caster.getMaxHealth() * 0.15, byHealth(lightHealing));
        CombatSourceContext.heal(this, caster, HealingContext.isPlayerCombat(caster, target) ? healing * 0.65 : healing);
        readyWeapon(caster);
        SkillModel.ring(look, chest, new Vector(0, 1, 0), THEME, 1.4f, 0.4f, 6);
        SkillSound.play(caster, "inquisitor/heal", 0.8f, 1.2f);
        endSpell();
    }
}
