package de.erethon.spellbook.spells.paladin.inquisitor;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.entity.ItemDisplay;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Combo;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.combat.SkillField;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.paladin.CatchTiming;
import de.erethon.spellbook.spells.paladin.OwnWeapon;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Throws the own spear through everyone on its way. It sticks where it lands until the key is pressed again, then it
 * tears loose, gets faster and faster, hits everyone again and drags them along to the caster. Whoever presses as it
 * arrives catches it in a spin and can soon throw again. Smite and Holy Fire can use it while it is out.
 */
@Controls(Control.PULL)
public class Condemn extends InquisitorBaseSpell implements Recastable {

    private enum State {FLYING, STUCK, RETURNING, AT_HAND, SPINNING, DONE}

    private static final float LENGTH = 2.6f;
    private static final int EARLIEST_RECALL = 5;
    private static final int SHUDDER = 9;
    private static final double RETURN_START = 0.6, RETURN_GAIN = 1.3, RETURN_MOST = 1.6;
    private static final int SPIN_TICKS = 6;
    private static final double HAND_REACH = 1.4;
    private static final double MARK_RADIUS = 1.6;
    /** How close to the caster enemies are left. */
    private static final double DRAG_STOP = 2.2;
    private static final int LONGEST_DRAG = 16;

    /** When a player was last dragged by anybody, so that throws in a row do not hold them. */
    private static final Map<LivingEntity, Integer> LAST_DRAGGED = new WeakHashMap<>();

    private final double range = data.getDouble("range", 18);
    private final double speed = Math.max(0.5, data.getDouble("speed", 2.2));
    private final double width = data.getDouble("width", 1.1);
    private final int stayTicks = data.getInt("stayTicks", 100);
    private final double drag = data.getDouble("drag", 0.7);
    private final double catchDamage = data.getDouble("catchDamage", 0.7);
    private final double catchRadius = data.getDouble("catchRadius", 3.5);
    private final double catchCooldown = data.getDouble("catchCooldown", 3);
    private final double spinDistance = data.getDouble("spinDistance", 5);
    private final int playerDragPause = data.getInt("playerDragPause", 120);
    private final Set<LivingEntity> hit = new HashSet<>();
    /** Who is dragged, and where it began. */
    private final Map<LivingEntity, Location> dragged = new HashMap<>();
    private final CatchTiming timing = new CatchTiming();
    private State state = State.FLYING;
    private Location spear;
    private Vector way;
    private double left;
    private double pace = speed;
    private boolean falling;
    private int since;
    private OwnWeapon model;
    /** Whether it comes back from far enough for its spin to hurt. */
    private boolean swung;
    /** Around the place where it sticks: an area on the ground, or a sign on a wall. */
    private Telegraph mark;
    private ItemDisplay wallMark;
    private SkillField hold;

    public Condemn(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = (int) (range / speed) + stayTicks + 120;
    }

    /** Where the caster's thrown spear is, or null while they hold it. */
    static Location spearOf(LivingEntity caster) {
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            if (spell instanceof Condemn condemn && condemn.isOut()) return condemn.spear.clone();
        }
        return null;
    }

    /** The cast whose spear sticks in the ground right now, or null. */
    static Condemn planted(LivingEntity caster) {
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            if (spell instanceof Condemn condemn && condemn.state == State.STUCK) return condemn;
        }
        return null;
    }

    private boolean isOut() {
        return spear != null && state != State.AT_HAND && state != State.SPINNING && state != State.DONE;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        LivingEntity enemy = caster instanceof Player ? null : aimed(range, 60);
        Location eye = caster.getEyeLocation().add(0, -0.2, 0);
        way = enemy == null ? eye.getDirection() : middle(enemy).subtract(eye).toVector().normalize();
        eye.setRotation(0, 0);
        spear = eye;
        RayTraceResult wall = spear.getWorld().rayTraceBlocks(spear, way, range, FluidCollisionMode.NEVER, true);
        left = wall == null ? range : Math.max(0.2, wall.getHitPosition().distance(spear.toVector()) - 0.3);
        falling = wall == null;
        model = OwnWeapon.blade(look.shared(), caster, spear.clone().add(way.clone().multiply(1.3)), way, THEME, LENGTH);
        trackVfx(model.display());
        caster.swingMainHand();
        SkillModel.ring(look, spear.clone().add(way.clone().multiply(1.5)), way, THEME, 0.3f, 1.4f, 6);
        SkillSound.play(caster, "inquisitor/throw", 1f, 1f);
        return true;
    }

    @Override
    public boolean recast() {
        if (state == State.DONE || spear == null) return false;
        switch (state) {
            case FLYING, STUCK -> {
                if (currentTicks >= EARLIEST_RECALL) callBack();
            }
            case RETURNING -> timing.press(currentTicks, ticksLeft());
            case AT_HAND -> timing.press(currentTicks, 0);
            default -> { } // The spin is not over yet, and its press must not throw the spear again
        }
        return true;
    }

    @Override
    public Recast recastState() {
        if (spear == null || state == State.DONE || state == State.SPINNING) return Recast.OVER;
        if (state == State.FLYING || state == State.STUCK) return Recast.READY;
        return timing.isOpen() ? Recast.READY : Recast.SOON;
    }

    private double ticksLeft() {
        return (Math.sqrt(spear.distanceSquared(middle(caster))) - HAND_REACH) / pace;
    }

    private void callBack() {
        state = State.RETURNING;
        swung = spear.distance(middle(caster)) >= spinDistance;
        since = currentTicks;
        pace = RETURN_START;
        timing.start(currentTicks);
        hit.clear();
        if (hold != null) hold.close();
        unmark();
        keepAliveTicks = currentTicks + 80;
        Combo.note(caster, getClass());
        SkillSound.play(caster, "inquisitor/recall", 1f, 1f);
        SkillSound.play(spear, "inquisitor/stick", 0.7f, 1.3f);
        SkillModel.scatter(look, spear, new Vector(0, 1, 0), THEME, "shard", 3, 1, 0.8, 0.3f, 7);
        // The hand reaches for it, and the caster sees which way it comes from.
        Location hand = middle(caster);
        SkillModel.flash(look, hand, hand.toVector().add(spear.toVector().subtract(hand.toVector()).normalize().multiply(2)), THEME, "beam_twist", 0.3f, 6);
    }

    /** A blow from above drives the spear deeper. It stays longer. */
    void drive() {
        since = currentTicks;
        keepAliveTicks = Math.max(keepAliveTicks, currentTicks + stayTicks + 80);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (state == State.DONE || spear == null) return;
        if (!caster.isValid() || caster.isDead() || caster.getWorld() != spear.getWorld()) {
            end();
            return;
        }
        drag();
        switch (state) {
            case FLYING -> {
                double step = Math.min(pace, left);
                fly(step);
                left -= step;
                if (left <= 0.01) arrive();
            }
            case STUCK -> {
                int age = currentTicks - since;
                if (age <= SHUDDER) shudder(age);
                if (age >= (caster instanceof Player ? stayTicks : 8)) callBack();
            }
            case RETURNING -> comeBack();
            case AT_HAND -> {
                hover();
                if (timing.isCaught()) spin();
                else if (currentTicks - since >= CatchTiming.LATE_TICKS) lower();
            }
            case SPINNING -> turn(currentTicks - since);
            default -> { }
        }
    }

    private void fly(double step) {
        Location before = spear.clone();
        spear.add(way.clone().multiply(step));
        // Its tip is where it hits.
        model.move(spear.clone().subtract(way.clone().multiply(LENGTH * 0.3)));
        model.pose(new Vector3f(), way, currentTicks * 0.9, LENGTH, 1);
        SkillModel.flash(look, before, spear.toVector(), THEME, "beam_glow", state == State.RETURNING ? 0.7f : 0.5f, 6);
        for (LivingEntity enemy : enemies(before.clone().add(spear).multiply(0.5), step / 2 + width + 1, step / 2 + 2.5)) {
            // Its box, widened by the spear, has to be crossed by this step.
            var box = enemy.getBoundingBox().expand(width / 2);
            if (hit.contains(enemy) || !box.contains(before.toVector()) && box.rayTrace(before.toVector(), way, step) == null) continue;
            hit.add(enemy);
            pierce(enemy);
        }
    }

    private void pierce(LivingEntity enemy) {
        if (!lightHit(enemy, 1)) return;
        boolean back = state == State.RETURNING;
        judge(enemy, 1);
        showHit(enemy, way, 1, Impact.MEDIUM);
        // A whole row is heard as a row.
        SkillSound.play(enemy, "inquisitor/hit", 1f, back ? 0.85f : 1.1f);
        tell("inquisitor/toll", hit.size());
        if (BossControl.apply(caster, enemy, 15) || !back) return;
        int now = Bukkit.getCurrentTick();
        if (enemy instanceof Player) {
            Integer last = LAST_DRAGGED.get(enemy);
            if (last != null && now - last < playerDragPause) return;
            LAST_DRAGGED.put(enemy, now);
        }
        dragged.put(enemy, enemy.getLocation());
    }

    /** The end of its flight: it sticks in what it hit, or falls to the ground if it hit nothing. */
    private void arrive() {
        if (!falling) {
            stick();
            return;
        }
        falling = false;
        way = way.clone().setY(0).multiply(0.45).setY(-1).normalize();
        RayTraceResult ground = spear.getWorld().rayTraceBlocks(spear, way, 20, FluidCollisionMode.NEVER, true);
        if (ground == null) {
            callBack(); // Nothing below to stick in
            return;
        }
        left = Math.max(0.1, ground.getHitPosition().distance(spear.toVector()) - 0.3);
    }

    private void stick() {
        state = State.STUCK;
        since = currentTicks;
        hold = SkillField.open(SkillField.Kind.SPEAR, caster, THEME, 1.6,
                () -> state == State.STUCK ? List.of(spear.clone()) : List.of(), thrower -> { });
        model.move(spear.clone().subtract(way.clone().multiply(LENGTH * 0.3)));
        RayTraceResult struck = spear.getWorld().rayTraceBlocks(spear, way, 1.5, FluidCollisionMode.NEVER, true);
        if (struck != null && struck.getHitBlockFace() != null) {
            Vector out = struck.getHitBlockFace().getDirection();
            Location at = struck.getHitPosition().toLocation(spear.getWorld());
            if (out.getY() > 0.5) mark = telegraphCircle(at, MARK_RADIUS).aura().lasting(-1).show();
            else wallMark = trackVfx(SkillModel.spawn(look, at.add(out.clone().multiply(0.06)), THEME, "reticle_full", new Vector3f(1.8f), SkillVfx.projectileRotation(out)));
        }
        SkillModel.ring(look, spear, way, THEME, 0.3f, 1.6f, 7);
        SkillModel.scatter(look, spear, way.clone().multiply(-1), THEME, "shard", 4, 1.2, 0.8, 0.35f, 8);
        SkillSound.play(spear, "inquisitor/stick", 1f, 1f);
    }

    private void unmark() {
        if (mark != null) mark.close();
        if (wallMark != null) wallMark.remove();
    }

    /** The shaft swings out after the tip has stopped. */
    private void shudder(int age) {
        Vector side = new Vector(-way.getZ(), 0, way.getX());
        if (side.lengthSquared() < 0.01) side = new Vector(1, 0, 0);
        double swing = 0.22 * Math.cos(age * 2.1) * Math.max(0, 1 - age / (double) SHUDDER);
        model.pose(new Vector3f(), way.clone().add(side.normalize().multiply(swing)), 0, LENGTH, 1);
    }

    private void comeBack() {
        pace = Math.min(speed * RETURN_MOST, pace * RETURN_GAIN);
        Vector home = middle(caster).subtract(spear).toVector();
        double distance = home.length();
        if (timing.opens(ticksLeft())) {
            SkillSound.playTo(caster, "inquisitor/toll", 0.8f, 1.7f);
            SkillModel.ring(look, caster.getEyeLocation().add(caster.getLocation().getDirection().multiply(2)), caster.getLocation().getDirection(), THEME, 1f, 0.3f, 6);
        }
        if (distance > HAND_REACH + pace && currentTicks < keepAliveTicks - 20) {
            way = home.multiply(1 / distance);
            fly(pace);
            return;
        }
        if (distance > 0.1) {
            way = home.multiply(1 / distance);
            fly(Math.max(0.1, distance - HAND_REACH));
        }
        state = State.AT_HAND;
        since = currentTicks;
        keepAliveTicks = currentTicks + 40;
        if (timing.isCaught()) spin();
        else hover();
    }

    /** Upright at the right side, where a hand can grab it. */
    private void hover() {
        Vector ahead = ahead();
        Location hand = caster.getLocation().add(ahead.clone().multiply(0.9)).add(new Vector(-ahead.getZ(), 0, ahead.getX()).multiply(0.6)).add(0, 1, 0);
        model.move(hand);
        model.pose(new Vector3f(), new Vector(0, 1, 0).add(ahead.multiply(0.3)), 0, LENGTH * 0.8f, 2);
    }

    private void lower() {
        SkillSound.play(caster, "inquisitor/catch", 0.6f, 0.9f);
        caster.swingMainHand();
        finish();
    }

    /** Caught: the spear goes around once, and the next throw is ready soon. */
    private void spin() {
        state = State.SPINNING;
        since = currentTicks;
        caster.swingMainHand();
        long waiting = caster.getCooldownMillis(data) - (System.currentTimeMillis() - caster.getCooldown(data));
        hasten(caster, data, Math.max(0, waiting - Math.round(catchCooldown * 1000)));
        SkillSound.play(caster, "inquisitor/catch", 1.1f, 1f);
        SkillSound.playTo(caster, "impact/link", 0.8f, 1.2f);
        turn(0);
        if (!swung) return;
        Location chest = middle(caster);
        SkillModel.whirl(look, chest, THEME, "sweep", (float) catchRadius * 1.3f, (float) catchRadius * 2, -2.8f, SPIN_TICKS);
        for (LivingEntity enemy : enemies(caster.getLocation(), catchRadius, 2.5)) {
            Vector out = enemy.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
            if (!lightHit(enemy, catchDamage)) continue;
            judge(enemy, 1);
            showHit(enemy, out.lengthSquared() < 0.01 ? ahead() : out.normalize(), 1.1f, Impact.MEDIUM);
            hit.add(enemy);
        }
    }

    private void turn(int age) {
        if (age >= SPIN_TICKS) {
            finish();
            return;
        }
        // Fast at first, and it comes to rest in front.
        double done = 1 - Math.pow(1 - (age + 1) / (double) SPIN_TICKS, 2);
        Vector out = ahead().rotateAroundY(-Math.PI * 2 * done);
        model.move(middle(caster).add(out.clone().multiply(catchRadius * 0.55)));
        model.pose(new Vector3f(), out, 0, (float) catchRadius * 0.8f, 1);

    }

    /** Pulls everyone who hangs on the spear to just in front of the caster. */
    private void drag() {
        if (dragged.isEmpty()) return;
        if (state != State.RETURNING && currentTicks - since > LONGEST_DRAG) dragged.clear();
        boolean arrived = state != State.RETURNING;
        List<LivingEntity> there = new ArrayList<>();
        dragged.entrySet().removeIf(entry -> {
            LivingEntity enemy = entry.getKey();
            if (!enemy.isValid() || enemy.isDead() || enemy.getWorld() != caster.getWorld()) return true;
            Vector home = caster.getLocation().toVector().subtract(enemy.getLocation().toVector());
            double distance = home.clone().setY(0).length() - enemy.getWidth() / 2;
            if (distance <= DRAG_STOP) {
                Spellbook.push(caster, enemy, enemy.getVelocity().multiply(0.3));
                there.add(enemy);
                return true;
            }
            double most = drag * 2 * (enemy instanceof Player ? 0.45 : 1);
            double strength = Math.min(most, Math.min(arrived ? most : pace, (distance - DRAG_STOP) * 0.5 + 0.15));
            double lift = Math.clamp(home.getY() * 0.3, -0.3, 0.4) + 0.06;
            return !Spellbook.push(caster, enemy, home.setY(0).normalize().multiply(strength).setY(lift));
        });
        collide(there);
    }

    /** Enemies who came from different places and now run into each other. */
    private void collide(List<LivingEntity> there) {
        for (LivingEntity enemy : there) {
            for (LivingEntity other : enemies(enemy.getLocation(), 1.4, 2)) {
                if (other == enemy) continue;
                openings().throwOff(caster, enemy);
                openings().throwOff(caster, other);
            }
        }
    }

    private void finish() {
        if (!hit.isEmpty()) triggerTraits(hit);
        end();
    }

    private void end() {
        state = State.DONE;
        if (model != null) model.remove();
        endSpell();
    }

    @Override
    protected void cleanup() {
        state = State.DONE;
        if (hold != null) hold.close();
        unmark();
        super.cleanup();
    }
}
