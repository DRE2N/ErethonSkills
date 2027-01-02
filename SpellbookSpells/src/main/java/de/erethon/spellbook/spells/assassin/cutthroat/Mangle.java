package de.erethon.spellbook.spells.assassin.cutthroat;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.assassin.cutthroat.SharedHunt;
import de.erethon.spellbook.utils.SafeLanding;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;

/**
 * Threads of blood tie an enemy to the hand and are torn out, one for each Wound: what it would still bleed comes at once. The last rip is
 * the blow itself. With all Wounds the caster kicks off the enemy the way they walk. Any Wound interrupts what the enemy
 * casts, and a kill gives all the energy back.
 */
@Controls(Control.INTERRUPT)
public class Mangle extends CutthroatBaseSpell {

    private static final int RIP_GAP = 2;
    private static final int KICK_TICKS = 16;
    private static final double LEASH = 2.4;
    private static final double DRAG = 0.8;
    private static final float THREAD = 0.34f;

    private final int reach = data.getInt("range", 4);
    private final int delay = Math.max(1, data.getInt("strikeDelay", 8));
    private final int maximumWounds = Math.max(1, data.getInt("maximumWounds", 4));
    private final double bonusDamagePerStack = data.getDouble("bonusDamagePerStack", 0.2);
    private final double playerBonusPerStack = data.getDouble("playerBonusPerStack", 0.1);
    private final double bleedingShare = data.getDouble("bleedingShare", 1);
    private final double playerBleedingShare = data.getDouble("playerBleedingShare", 1);
    private final SharedHunt hunt = DisciplineTrait.find(caster, SharedHunt.class);
    private Telegraph warning;
    /** One between the hand and the enemy for each Wound that is still to be ripped open. */
    private final List<ItemDisplay> threads = new ArrayList<>();
    private int wounds;
    private int ripped;
    private int nextRip = delay;
    private boolean over;

    public Mangle(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = delay + RIP_GAP * maximumWounds + KICK_TICKS + 4;
    }

    @Override
    protected int castTicks() {
        return delay;
    }

    /** A dodge towards the enemy may be part of it. */
    @Override
    protected boolean endsWithDodge() {
        return false;
    }

    @Override
    public boolean isActing() {
        return !over;
    }

    @Override
    protected boolean onPrecast() {
        target = aimedStep(reach, 25);
        return super.onPrecast();
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        BladeDash.halt(caster);
        caster.swingMainHand();
        SkillSound.play(caster, "cutthroat/windup", 0.9f, 1f);
        if (target == null) {
            Vector way = caster.getEyeLocation().getDirection();
            SkillModel.cut(look, caster.getEyeLocation().add(way.clone().multiply(1.9)).add(0, -0.3, 0), way, THEME, "rake", 2.4f, 0.9f, 7);
            if (caster.isOnGround()) dash(forward(), 0.4);
            missed();
            over = true;
            return true;
        }
        Vector way = towards();
        tie(Math.clamp(wounds(target), 1, maximumWounds));
        SkillSound.play(target, "cutthroat/stab", 0.7f, 0.8f);
        warning = telegraphCircle(target.getLocation(), target.getWidth() / 2 + 1).gather().charge(delay).follow(target).show();
        return true;
    }

    private Location hand() {
        return caster.getEyeLocation().add(caster.getEyeLocation().getDirection().multiply(0.6)).add(0, -0.5, 0);
    }

    /** Each thread starts a bit apart from the next, or they would merge in front of the hand. */
    private Location finger(int thread) {
        return hand().add(0, (1.5 - thread) * 0.13, 0);
    }

    /** Adds or takes away threads until there are this many. */
    private void tie(int count) {
        while (threads.size() > count) threads.removeLast().remove();
        while (threads.size() < count) {
            threads.add(trackVfx(SkillModel.beam(look, finger(threads.size()), end(threads.size()).toVector(), THEME, "thread", THREAD)));
        }
    }

    /** Where a thread is stuck in the enemy. They are spread like fingers. */
    private Location end(int thread) {
        Vector side = towards().setY(0).crossProduct(new Vector(0, 1, 0));
        if (side.lengthSquared() > 0.01) side.normalize();
        double out = (thread % 2 == 0 ? -1 : 1) * (0.25 + 0.05 * thread);
        return middle(target).add(side.multiply(out * target.getWidth())).add(0, (1.5 - thread) * 0.24 * target.getHeight(), 0);
    }

    private Vector towards() {
        return middle(target).subtract(caster.getEyeLocation()).toVector();
    }

    private boolean isInReach() {
        if (!target.isValid() || target.isDead() || !caster.isValid() || caster.getWorld() != target.getWorld()) return false;
        Vector way = towards();
        return way.length() <= reach + 1 + target.getWidth() / 2 && way.lengthSquared() > 0.01 && caster.hasLineOfSight(target);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (over) {
            if (target == null || currentTicks >= nextRip + KICK_TICKS) endSpell();
            return;
        }
        if (!isInReach()) {
            // Whoever got away before the first rip cost no more than a blow into the air.
            if (ripped == 0) missed();
            finish();
            return;
        }
        for (int i = 0; i < threads.size(); i++) SkillModel.stretch(threads.get(i), finger(i).toVector(), end(i).toVector(), THREAD);
        // The threads drag the caster along with somebody who runs.
        if (towards().length() - target.getWidth() / 2 > LEASH && !caster.isSneaking()) rush(target, 1.5, DRAG);
        if (currentTicks < nextRip) return;
        if (ripped == 0) {
            wounds = Math.min(maximumWounds, wounds(target));
            tie(Math.max(1, wounds));
        }
        nextRip = currentTicks + RIP_GAP;
        rip();
    }

    private void rip() {
        ripped++;
        boolean last = ripped >= wounds;
        double damage = wounds == 0 ? 0 : woundDamage(target, 1) * (target instanceof Player ? playerBleedingShare : bleedingShare);
        if (last) {
            damage += Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, Attribute.ADVANTAGE_PHYSICAL)
                    * (1 + wounds * (target instanceof Player ? playerBonusPerStack : bonusDamagePerStack)) * opening(target);
        }
        Vector way = towards();
        Location at = middle(target);
        float size = 2.7f + 0.3f * ripped + (last ? 0.7f : 0);
        caster.swingMainHand();
        if (!threads.isEmpty()) {
            // It snaps back to the hand.
            Location torn = end(threads.size() - 1);
            threads.removeLast().remove();
            SkillModel.fly(look, torn, hand().subtract(torn).toVector(), THEME, "shard", 1.8f, 0.6f, 4);
        }
        // Each rip at another angle and larger than the one before. The last one is crossed.
        float roll = -0.9f + 0.65f * (ripped - 1);
        SkillModel.cut(look, at, way, THEME, "rake", size, roll, 6);
        if (last) SkillModel.cut(look, at, way, THEME, "rake", size, roll + (float) Math.PI / 2, 7);
        // Whoever dodged the first rip is free.
        if (!deal(target, damage, PDamageType.PHYSICAL)) {
            finish();
            return;
        }
        if (last) finisher(target);
        if (ripped == 1 && wounds > 0 && !BossControl.apply(caster, target, 40 + 10 * wounds)) breakCasts(target);
        if (wounds == 0) BossControl.apply(caster, target, 25);
        if (wounds > 0) {
            closeWounds(target, 1);
            SkillModel.scatter(look, at, null, THEME, "shard", 6, 2.2, 1, 0.5f, 10);
            SkillSound.play(at, "cutthroat/deep", last ? 1.2f : 0.7f, last ? 0.85f : 1.05f + 0.1f * ripped);
            if (hunt != null) hunt.share(target, ripped, maximumWounds);
        }
        if (target.isDead()) {
            wounds = ripped;
            impact(target, way, Impact.MEDIUM);
            caster.addEnergy(energyCost);
            SkillSound.playTo(caster, "cutthroat/ready", 1f, 1.3f);
            finish();
            return;
        }
        if (!last) {
            impact(target, way, Impact.LIGHT);
            return;
        }
        boolean all = wounds >= maximumWounds;
        showHit(target, way, 1 + 0.2f * wounds, all ? Impact.HEAVY : Impact.MEDIUM);
        if (wounds > 0) SkillModel.pop(look, at, THEME, "shell", 0.4f, size, 7);
        finish();
        if (all) kickOff();
    }

    /** Forward goes over the enemy to their back, everything else away from them. */
    private void kickOff() {
        if (!(caster instanceof Player)) return;
        Vector to = target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        double gap = to.length();
        if (gap < 0.01) return;
        to.normalize();
        Vector way = walkInput();
        if (way.isZero()) way = to.clone().multiply(-1);
        boolean across = way.dot(to) > 0.6;
        if (across) {
            passThrough(target);
            // So many blocks that the caster lands right behind them.
            caster.setVelocity(to.multiply(Math.min(1, (gap + target.getWidth() / 2 + 1.6) / 8)).setY(Math.min(0.9, 0.3 + 0.18 * target.getHeight())));
        } else {
            caster.setVelocity(way.multiply(0.75).setY(0.42));
        }
        SafeLanding.grant(caster);
        SkillModel.ring(look, caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 0.4f, 2.2f, 8);
        SkillSound.play(caster, "cutthroat/leap", 0.9f, 1.2f);
    }

    private void finish() {
        over = true;
        nextRip = currentTicks;
        tie(0);
        if (warning != null) warning.close();
    }

    @Override
    protected void cleanup() {
        if (warning != null) warning.close();
        super.cleanup();
    }
}
