package de.erethon.spellbook.spells.paladin.hierophant;

import de.erethon.spellbook.utils.SafeLanding;

import de.erethon.spellbook.spells.paladin.OwnWeapon;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.SkillField;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;

import org.bukkit.Location;
import org.bukkit.attribute.Attribute;

import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Vector3f;


import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * A leap with the glaive raised that ends in a blow which splits the ground, farther after a sprint. Enemies in the air
 * are struck down. Kindled a wall of fire runs on from it, takes enemies along and gives Power to the allies it passes.
 * Whoever walks forward rides on it and can jump off.
 */
@Controls(Control.KNOCKBACK)
public class HierophantsVerdict extends HierophantBaseSpell {

    /** At how many places of the wall shots catch fire. */
    private static final int FLAMES = 7;
    /** Drag in the air, and how many ticks before the blow the caster comes down. */
    private static final double DRAG = 0.91;
    private static final int DIVE_TICKS = 2;
    /** How far the wall stands in front of what it has burnt already. */
    private static final double WALL_AHEAD = 0.5;
    private static final float FOOT_WIDTH = 0.55f;

    private final double range = data.getDouble("range", 6);
    private final double halfWidth = data.getDouble("halfWidth", 1.1);
    private final int delay = Math.max(3, data.getInt("delayTicks", 8));
    private final double wallRange = data.getDouble("wallRange", 16);
    private final double wallWidth = data.getDouble("wallWidth", 5);
    private final double wallSpeed = Math.max(0.2, data.getDouble("wallSpeed", 0.75));
    /** What is left of the wall for those the blow has hit already. */
    private final double wallShareAfterBlow = data.getDouble("wallShareAfterBlow", 0.4);
    private final int powerStacks = data.getInt("powerStacks", 5);
    private final int powerTicks = data.getInt("powerTicks", 100);
    private final Set<LivingEntity> struck = new HashSet<>();
    private final Set<LivingEntity> cut = new HashSet<>();
    private final Set<LivingEntity> warmed = new HashSet<>();
    private double far;
    /** The bright line on the ground that the fire stands on. */
    private ItemDisplay foot;

    private SkillField fire;
    private Location origin;
    private Vector way;
    private Vector side;
    private Telegraph lane;
    private double travelled;
    private final double leap = data.getDouble("leap", 2.8);
    private final double sprintLeap = data.getDouble("sprintLeap", 5);
    private final double jumpOff = data.getDouble("jumpOff", 1.25);
    private OwnWeapon glaive;
    private boolean landed;
    private Telegraph wall;
    private boolean riding;
    private boolean jumpFree;

    public HierophantsVerdict(LivingEntity caster, SpellData spellData) {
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
        way = facing();
        side = new Vector(-way.getZ(), 0, way.getX());
        origin = level(caster.getLocation());
        if (kindled) ignite();
        far = leapOff();
        mark(delay);
        SkillSound.play(caster, "hierophant/raise", 1f, kindled ? 0.85f : 1f);
        glaive = OwnWeapon.blade(look, caster, held(0), new Vector(0, 1, 0), THEME, 3.4f);
        trackVfx(glaive.display());
        caster.swingMainHand();
        return true;
    }

    /** Shown where the blow will land, not where the leap begins. */
    private void mark(int ticks) {
        lane = telegraphLane(origin.clone().add(way.clone().multiply(far)), way, kindled ? wallRange : range, kindled ? wallWidth : halfWidth * 2).charge(ticks).show();
    }

    /** @return how far the leap goes, which is not at all while sneaking */
    private double leapOff() {
        if (caster.isSneaking() || caster.isInsideVehicle()) return 0;
        double far = caster instanceof Player player && player.isSprinting() ? sprintLeap : leap;
        LivingEntity enemy = aimed(range + far, 25);
        // Nobody jumps over the one they want to hit.
        if (enemy != null) far = Math.min(far, Math.max(0, enemy.getLocation().distance(caster.getLocation()) - enemy.getWidth() / 2 - 1.8));
        double speed = far * (1 - DRAG) / (1 - Math.pow(DRAG, delay));
        SafeLanding.grant(caster);
        caster.setVelocity(way.clone().multiply(speed).setY(0.42));
        SkillModel.ring(look, origin.clone().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, 0.4f, 2.4f, 8);
        return far;
    }

    /** Over the head at first, and down in front at the end. */
    private Location held(double down) {
        Vector out = way.clone().multiply(Math.sin(down * Math.PI / 2)).setY(Math.cos(down * Math.PI / 2));
        return caster.getLocation().add(0, 1.4 - 0.9 * down, 0).add(out.multiply(1.5)).add(side.clone().multiply(0.35));
    }

    private void showGlaive() {
        // Drawn back behind the head, then down within the last ticks.
        double down = currentTicks < delay - DIVE_TICKS ? -0.35 * currentTicks / Math.max(1, delay - DIVE_TICKS)
                : Math.min(1.15, -0.35 + 1.5 * (currentTicks - delay + DIVE_TICKS) / DIVE_TICKS);
        glaive.move(held(down));
        glaive.pose(new Vector3f(), way.clone().multiply(Math.sin(down * Math.PI / 2)).setY(Math.cos(down * Math.PI / 2)), 0, 3.4f, 1);
    }

    @Override
    protected boolean catchesFire() {
        return origin != null && currentTicks <= delay;
    }

    @Override
    protected void ignite() {
        super.ignite();
        keepAliveTicks = delay + (int) (wallRange / wallSpeed) + 10;
        if (lane != null && currentTicks < delay) {
            lane.close();
            mark(delay - currentTicks);
        }
        if (currentTicks == delay && wall == null && travelled == 0 && landed) light();
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (origin == null) return;
        if (currentTicks <= delay + 4) showGlaive();
        else if (glaive != null) {
            glaive.remove();
            glaive = null;
        }
        if (currentTicks == delay - DIVE_TICKS && !caster.isOnGround()) caster.setVelocity(caster.getVelocity().setY(-0.75));

        if (currentTicks == delay) {
            strike();
        } else if (currentTicks > delay && kindled) {
            roll();
        }
    }

    private void strike() {
        if (!caster.isValid() || caster.isDead() || caster.getWorld() != origin.getWorld()) {
            kindled = false;
            endSpell();
            return;
        }
        origin = level(caster.getLocation());
        caster.setVelocity(caster.getVelocity().multiply(0.2));
        landed = true;
        inStyle(Telegraph.crack(origin.clone().add(way.clone().multiply(0.8)), way, range - 0.8, 0.6, 3, 32)).color(FIRE, FIRE_CORE).show();
        caster.swingMainHand();
        Location front = origin.clone().add(way.clone().multiply(1.8)).add(0, 1.2, 0);
        SkillModel.cut(look, front, way, THEME, "slash", 4.5f, (float) Math.PI / 2, 7);
        for (int i = 1; i <= 4; i++) {
            SkillModel.scatter(look, origin.clone().add(way.clone().multiply(range * i / 4)).add(0, 0.2, 0), new Vector(0, 1, 0),
                    THEME, "shard", 2, 1.3, 0.5, 0.5f, 8 + i);
        }
        SkillSound.play(front, "hierophant/verdict", 1.3f, 1f);
        for (LivingEntity enemy : enemies(origin.clone().add(way.clone().multiply(range / 2)), range / 2 + 1.5, 3)) {
            if (!isAhead(enemy, 0, range, halfWidth)) continue;
            if (!hit(enemy, finisher(enemy), Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL, "normalDamage")) continue;
            struck.add(enemy);
            boolean down = openings().slam(caster, enemy, Impact.HEAVY);
            showHit(enemy, down ? new Vector(0, -1, 0) : way, 1.3f, Impact.HEAVY);
            BossControl.apply(caster, enemy, 25);
            enemy.addEffect(caster, Spellbook.getEffectData("Weakness"), 40, 1);
        }
        if (!struck.isEmpty()) triggerTraits(struck);
        cut.addAll(struck);
        struck.clear();
        if (kindled) light();
    }

    private void light() {
        fire = lightsShots(() -> kindled ? IntStream.range(0, FLAMES).mapToObj(this::flame).toList() : List.of());
        // Gold for everybody, as the lane has warned already. Allies want to shoot through it.
        wall = inStyle(Telegraph.rectangle(origin.clone().add(way.clone().multiply(WALL_AHEAD)), wallWidth, 1.2, way))
                .volume(TelegraphVolume.CURTAIN).color(FIRE, FIRE_CORE).aura().shared(true).show();
        foot = trackVfx(SkillModel.beam(look.shared(), edge(origin, -0.5), edge(origin, 0.5).toVector(), THEME, "beam_glow", FOOT_WIDTH));
        SkillSound.play(origin, "hierophant/wall", 1.3f, 1f);
        if (caster instanceof Player player) {
            riding = player.getCurrentInput().isForward() && !player.isSneaking();
            jumpFree = !player.getCurrentInput().isJump();
        }
    }

    /** @param share across the wall, from -0.5 to 0.5 */
    private Location edge(Location middle, double share) {
        return middle.clone().add(way.clone().multiply(WALL_AHEAD)).add(side.clone().multiply(share * wallWidth)).add(0, 0.12, 0);
    }

    /** The caster stands on the fire as long as they walk forward. */
    private void ride(Location middle) {
        if (!(caster instanceof Player player) || !riding) return;
        var input = player.getCurrentInput();
        if (!input.isJump()) jumpFree = true;
        boolean jumps = input.isJump() && jumpFree;
        Vector away = middle.toVector().subtract(caster.getLocation().toVector());
        if (jumps || !input.isForward() || player.isSneaking() || away.clone().setY(0).lengthSquared() > 9) {
            riding = false;
            SafeLanding.grant(caster);
            if (jumps) {
                caster.setVelocity(way.clone().multiply(jumpOff).setY(0.6));
                SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, 0.5f, 3f, 8);
                SkillSound.play(caster, "hierophant/release", 1f, 1.2f);
            }
            return;
        }
        // Held just behind the front and a step above the ground.
        Vector pull = away.subtract(way.clone().multiply(1.1)).multiply(0.35).setY(0);
        double rise = Math.clamp((middle.getY() + 0.7 - caster.getLocation().getY()) * 0.35, -0.5, 0.45);
        caster.setVelocity(way.clone().multiply(wallSpeed).add(pull).setY(rise));
    }

    private void goOut() {
        kindled = false;
        riding = false;
        if (wall != null) wall.close();
        if (foot != null) foot.remove();
        keepAliveTicks = Math.max(currentTicks + 1, delay + 13);
    }

    private boolean isAhead(LivingEntity enemy, double from, double to, double half) {
        Vector offset = enemy.getLocation().toVector().subtract(origin.toVector()).setY(0);
        double reach = enemy.getWidth() / 2;
        double forward = offset.dot(way);
        return forward >= from - reach && forward <= to + reach && Math.abs(offset.dot(side)) <= half + reach;
    }

    private Location flame(int index) {
        double across = (index / (FLAMES - 1.0) - 0.5) * wallWidth;
        // The middle runs ahead a little.
        double ahead = travelled + 0.8 - Math.abs(across) * 0.25;
        return level(origin.clone().add(way.clone().multiply(ahead)).add(side.clone().multiply(across)).add(0, 0.6, 0)).add(0, 1, 0);
    }

    private void roll() {
        double before = travelled;
        travelled += wallSpeed;
        Location middle = origin.clone().add(way.clone().multiply(travelled));
        if (travelled >= wallRange || !level(middle).add(0, 1.2, 0).getBlock().isPassable()) {
            for (int i = 0; i < FLAMES; i++) SkillModel.scatter(look, flame(i), way, THEME, "tongue", 1, 1.4, 0.8, 1f, 9);
            goOut();
            return;
        }
        Location ground = level(middle);
        wall.move(ground.clone().add(way.clone().multiply(WALL_AHEAD)));
        SkillModel.stretch(foot, edge(ground, -0.5).toVector(), edge(ground, 0.5).toVector(), FOOT_WIDTH);
        ride(ground);
        for (LivingEntity ally : middle.getNearbyLivingEntities(wallWidth / 2 + 1.5, 3, wallWidth / 2 + 1.5, this::isAlly)) {
            if (warmed.contains(ally) || !isAhead(ally, before - 1.2, travelled + 0.6, wallWidth / 2)) continue;
            warmed.add(ally);
            give(ally, "Power", powerTicks, powerStacks);
            SkillModel.ring(look.shared(), ally.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 0.4f, 1.8f, 8);
        }
        for (LivingEntity enemy : enemies(middle, wallWidth / 2 + 1.5, 3)) {
            if (struck.contains(enemy) || !isAhead(enemy, before - 0.6, travelled + 0.6, wallWidth / 2)) continue;
            struck.add(enemy);
            if (!hit(enemy, cut.contains(enemy) ? wallShareAfterBlow : 1, Attribute.ADVANTAGE_MAGICAL, PDamageType.MAGIC, "empoweredDamage")) continue;
            burn(enemy);
            showHit(enemy, way, 1.3f, Impact.HEAVY);
            SkillSound.play(enemy, "hierophant/hit", 1f, 1f);
            if (!BossControl.apply(caster, enemy, 35)) {
                Spellbook.push(caster, enemy, way.clone().multiply(enemy instanceof Player ? 0.6 : 0.95).setY(0.25));
            }
        }
    }

    @Override
    protected void cleanup() {
        if (fire != null) fire.close();
        if (wall != null) wall.close();
        if (lane != null && currentTicks < delay) lane.close();
        super.cleanup();
    }
}
