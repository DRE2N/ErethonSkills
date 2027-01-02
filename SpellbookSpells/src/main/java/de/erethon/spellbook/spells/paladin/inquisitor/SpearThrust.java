package de.erethon.spellbook.spells.paladin.inquisitor;

import de.erethon.spellbook.spells.paladin.OwnWeapon;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.AimHelp;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Vector3f;


import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * A long thrust with the own spear. Whoever is hit by its tip gets twice the Judgement, and the next thrust is ready at
 * once. The second one reaches farther, the third one goes through everyone. Between two blows there is always time to
 * react: a thrust that is pressed sooner draws back first.
 */
public class SpearThrust extends InquisitorBaseSpell {

    private static final int MOST_THRUSTS = 3;
    private static final double DRAW_BACK = 0.7;
    private static final int SPEAR_TICKS = 6;
    private static final float LENGTH = 2.6f;
    /** Where the middle of the spear is before and after the thrust. */
    private static final double AT_HAND = 0.8, LOWER = 0.3;

    /** The thrust each caster used last. */
    private static final Map<LivingEntity, SpearThrust> LAST = new WeakHashMap<>();

    private final double tipLength = data.getDouble("tipLength", 1.7);
    private final double tipDamage = data.getDouble("tipDamage", 1.35);
    private final double width = data.getDouble("width", 1.2);
    private final int maxTargets = data.getInt("maxTargets", 3);
    private final double reachPerThrust = data.getDouble("reachPerThrust", 0.8);
    private final double nextDamage = data.getDouble("nextDamage", 0.75);
    private final int nextTicks = data.getInt("nextTicks", 40);
    private final int pauseTicks = data.getInt("pauseTicks", 7);
    private final int lastDrawTicks = data.getInt("lastDrawTicks", 5);
    private int number = 1;
    private double reach;
    private OwnWeapon spear;
    private Vector aim;
    /** When the cooldown would have begun, while the next thrust is free. */
    private Long saved;
    private int strikeAt = 1;
    private int struckAt = -1000;
    private int freeUntil;

    public SpearThrust(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = nextTicks + 10;
    }

    @Override
    protected int castTicks() {
        return strikeAt > 1 ? strikeAt : 0;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        SpearThrust before = LAST.put(caster, this);
        if (before != null && before.saved != null && Bukkit.getCurrentTick() <= before.freeUntil) {
            number = Math.min(MOST_THRUSTS, before.number + 1);
            before.saved = null;
            strikeAt = Math.max(number == MOST_THRUSTS ? lastDrawTicks : 1, pauseTicks - (Bukkit.getCurrentTick() - before.struckAt));
            keepAliveTicks += strikeAt;
        }
        reach = data.getDouble("range", 5) + reachPerThrust * (number - 1);
        step();
        if (strikeAt == 1) caster.swingMainHand();
        // The spear is on its way before it hits.
        Location from = eye();
        Vector way = way(from);
        // From below the view, and its tip still ends up where the caster aims.
        aim = lowered(way);
        spear = OwnWeapon.blade(look, caster, spearPlace(from), aim, THEME, LENGTH);
        trackVfx(spear.display());
        if (strikeAt == 1) {
            SkillSound.play(caster, "inquisitor/thrust", 1f, 0.9f + 0.15f * number);
        } else {
            SkillSound.play(caster, "inquisitor/call", 0.6f, 1.5f + 0.1f * number);
            if (number == MOST_THRUSTS) telegraphLane(floor(caster.getLocation()), ahead(), reach, width).charge(strikeAt).show();
        }
        return true;
    }

    private Vector lowered(Vector way) {
        return way.clone().multiply(reach).add(new Vector(0, LOWER, 0)).normalize();
    }

    /** The body goes along, but not so close that the tip would miss. */
    private void step() {
        LivingEntity enemy = aimed(reach + AimHelp.step(null), 25);
        if (enemy != null) {
            AimHelp.stepTo(caster, enemy, reach - tipLength * 0.5);
            return;
        }
        if (!caster.isOnGround() || caster.isSneaking()) return;
        Vector ahead = ahead();
        if (hasGround(caster.getLocation().add(ahead))) caster.setVelocity(caster.getVelocity().add(ahead.multiply(0.3)));
    }

    /** All the way out with the blow, then slowly back to the hand. */
    private Location spearPlace(Location from) {
        if (currentTicks < strikeAt) {
            double back = strikeAt == 1 ? 0 : DRAW_BACK * currentTicks / (strikeAt - 1);
            return from.clone().subtract(0, LOWER, 0).add(aim.clone().multiply(AT_HAND - back));
        }
        double out = 1 - (currentTicks - strikeAt) / (double) SPEAR_TICKS;
        double middle = AT_HAND + Math.max(0, reach - LENGTH / 2 - AT_HAND) * out * (2 - out);
        return from.clone().subtract(0, LOWER, 0).add(aim.clone().multiply(middle));
    }

    private Location eye() {
        return caster.getEyeLocation().add(0, -0.3, 0);
    }

    private Vector way(Location from) {
        LivingEntity enemy = caster instanceof Player ? null : aimed(reach + 1, 60);
        return enemy == null ? helped(from.getDirection(), reach) : middle(enemy).subtract(from).toVector().normalize();
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (currentTicks == strikeAt) {
            if (strikeAt > 1) {
                caster.swingMainHand();
                SkillSound.play(caster, "inquisitor/thrust", 1f, 0.9f + 0.15f * number);
            }
            strike();
        }
        if (currentTicks < strikeAt + SPEAR_TICKS) {
            if (strikeAt > 1 && currentTicks <= strikeAt) {
                aim = lowered(way(eye()));
                spear.pose(new Vector3f(), aim, 0, LENGTH, 1);
            }
            spear.move(spearPlace(eye()));
            return;
        }
        if (spear != null) spear.remove();
        spear = null;
        if (saved == null || Bukkit.getCurrentTick() > freeUntil) endSpell();
    }

    private void strike() {
        struckAt = Bukkit.getCurrentTick();
        Location from = eye();
        Vector way = way(from);
        RayTraceResult wall = from.getWorld().rayTraceBlocks(from, way, reach, FluidCollisionMode.NEVER, true);
        double free = wall == null ? reach : wall.getHitPosition().distance(from.toVector());
        boolean last = number == MOST_THRUSTS;
        SkillModel.flash(look, from.clone().add(way), from.toVector().add(way.clone().multiply(Math.max(1.2, free))), THEME, "beam_glow", last ? 0.9f : 0.55f, 6);
        // One small ring for every thrust in a row.
        for (int i = 0; i < number; i++) {
            SkillModel.ring(look, from.clone().add(way.clone().multiply(Math.max(1.4, free * (0.85 - 0.2 * i)))), way, THEME, 0.25f, 1f + 0.2f * i, 6);
        }
        List<LivingEntity> line = enemies(from.clone().add(way.clone().multiply(reach / 2)), reach / 2 + 1.5, reach / 2 + 2).stream()
                .filter(target -> target.getBoundingBox().expand(width / 2).rayTrace(from.toVector(), way, free) != null
                        || target.getBoundingBox().contains(from.toVector()))
                .sorted(Comparator.comparingDouble(target -> middle(target).distanceSquared(from)))
                .limit(last ? 50 : maxTargets).toList();
        boolean tipped = false;
        boolean any = false;
        for (LivingEntity target : line) {
            boolean tip = last || middle(target).distance(from) - target.getWidth() / 2 >= reach - tipLength;
            double factor = (tip ? tipDamage : 1) * (number > 1 ? nextDamage : 1) * (last ? finisher(target) : 1);
            if (!spearHit(target, factor)) continue;
            any = true;
            judge(target, tip ? 2 : 1);
            BossControl.apply(caster, target, tip ? 35 : 25);
            showHit(target, way, tip ? 1.4f : 1, last ? Impact.HEAVY : tip ? Impact.MEDIUM : Impact.LIGHT);
            if (!tip) continue;
            tipped = true;
            SkillModel.ring(look, middle(target), way, THEME, 0.3f, last ? 2.6f : 1.8f, 7);
        }
        if (any) SkillSound.play(line.getFirst(), tipped ? "inquisitor/tip" : "inquisitor/hit", 1f, tipped ? 0.85f + 0.15f * number : 1f);
        else if (wall != null) {
            Location at = wall.getHitPosition().toLocation(from.getWorld());
            SkillModel.scatter(look, at, way.clone().multiply(-1), THEME, "shard", 4, 1.2, 0.7, 0.35f, 7);
            SkillSound.play(at, "inquisitor/stick", 0.4f, 1.5f);
        }
        if (tipped && !last && caster instanceof Player) free();
        if (any) triggerTraits(line.getFirst());
    }

    private void free() {
        saved = caster.getUsedSpells().remove(data);
        freeUntil = Bukkit.getCurrentTick() + nextTicks;
        SkillSound.playTo(caster, "impact/link", 0.7f, 1 + 0.2f * number);
    }

    /** Whoever does not use the free thrust waits for the usual cooldown. */
    @Override
    protected void cleanup() {
        if (saved != null && LAST.get(caster) == this) caster.getUsedSpells().putIfAbsent(data, saved);
        saved = null;
        super.cleanup();
    }
}
