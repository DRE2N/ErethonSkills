package de.erethon.spellbook.spells.warrior.vanguard;

import de.erethon.spellbook.spells.warrior.HeldBlade;
import org.bukkit.Color;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.utils.SafeLanding;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Leaps ahead, steady on the way, throws everyone around up and breaks the ground with the own weapon, which grows over the head on the way up. Slabs of rock stay standing around the crater,
 * and Sweeping Cleave sends those in front of it flying.
 */
@Controls({Control.LAUNCH, Control.STUN, Control.INTERRUPT})
public class WarStomp extends VanguardBaseSpell {

    static final String SEISMIC_TAG = "vanguard.seismic";
    /** Players already stand still for the windup of every ultimate. */
    private static final int CREATURE_WINDUP = 20;
    /** When creatures are at the top of their flight and get stunned, which pulls them down. */
    private static final int FALL_TICKS = 8;
    /** How much longer than the windup Stability lasts. */
    private static final int STEADY_AFTER = 10;
    private static final int SEISMIC_TICKS = 60;
    private static final Color DULL = Color.fromRGB(0x5A4030), GLOW = Color.fromRGB(0xB4561E);
    private static final double AXE_SIZE = 2.6;
    private static final int AXE_STAYS = 9;

    private final double shockwaveRadius = data.getDouble("shockwaveRadius", 5);
    private final double shockwaveHeight = data.getDouble("shockwaveHeight", 3);
    private final int windup = caster instanceof Player ? Math.max(5, data.getInt("windupTicks", 10)) : CREATURE_WINDUP;
    private final int leap = windup / 5;
    /** From here on the caster is pulled back to the ground. */
    private final int dive = windup - 3;
    private final double launchSpeed = data.getDouble("launchSpeed", 0.7);
    private final double playerLaunchSpeed = data.getDouble("playerLaunchSpeed", 0.42);
    private final int stabilityStacks = data.getInt("stabilityStacks", 2);
    private final int mobStaggerTicks = data.getInt("mobStaggerTicks", 12);
    private final int bossControlPressure = data.getInt("bossControlPressure", 100);
    private final int slabCount = data.getInt("slabs", 6);
    private final int slabTicks = data.getInt("slabTicks", 160);
    private final double slabDamage = data.getDouble("slabDamage", 0.35);
    private final double slabRange = data.getDouble("slabRange", 14);
    private final double slabSpeed = data.getDouble("slabSpeed", 1.3);
    private final double leapHeight = data.getDouble("leapHeight", 0.75);
    private final double leapForward = data.getDouble("leapForward", 0.4);
    private final EffectData stability = Spellbook.getEffectData("Stability");
    private final EffectData stun = Spellbook.getEffectData("Stun");
    private final int groundPieces = data.getInt("groundPieces", 9);
    private final List<Slab> slabs = new ArrayList<>();
    private final List<Clod> clods = new ArrayList<>();
    private final Set<LivingEntity> shaken = new HashSet<>();
    private Telegraph warning;
    private HeldBlade axe;
    /** The ground glows for as long as the enemies are shaken. */
    private Telegraph embers;
    private boolean leapt;

    public WarStomp(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = windup + Math.max(SEISMIC_TICKS, slabTicks) + 2;
    }

    @Override
    protected int castTicks() {
        return windup;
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
        if (caster instanceof Player && stability != null && stabilityStacks > 0) caster.addEffect(caster, stability, windup + STEADY_AFTER, stabilityStacks);
        warning = telegraphCircle(caster.getLocation(), shockwaveRadius).volume(TelegraphVolume.ERUPTION).height(shockwaveHeight * 2)
                .charge(windup).follow(caster).show();
        SkillSound.play(caster, "vanguard/roar", 1.4f, 1f);
        SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, (float) shockwaveRadius * 1.6f, 0.8f, 12);
        axe = trackVfx(new HeldBlade(look, overhead(), HeldWeapon.of(caster), THEME, "axe", 1, raised(), -Math.PI / 2));
        HeldBlade rising = axe;
        after(1, () -> rising.pose(new Vector(), AXE_SIZE, raised(), -Math.PI / 2, Math.max(3, windup - 7)));
        return true;
    }

    /** Over the head, a little to the side of the view. */
    private Location overhead() {
        Vector way = facing();
        return caster.getLocation().add(-way.getZ() * 0.45, caster.getHeight() * 1.05, way.getX() * 0.45);
    }

    private Vector raised() {
        return new Vector(0, 1, 0).subtract(facing().multiply(0.5));
    }

    /** The axe comes down ahead of the caster. Its edge keeps looking along the swing. */
    private void bringDown(int ticks) {
        Vector way = facing();
        axe.pose(way.clone().multiply(1.2).setY(0.4), AXE_SIZE, way.setY(-0.9), Math.PI / 2, ticks);
    }

    @Override
    protected void onTick() {
        if (axe != null && currentTicks < windup) axe.move(overhead());
        slabs.removeIf(Slab::tick);
        clods.removeIf(Clod::tick);
        super.onTick();
        if (warning == null) return;
        if (!caster.isValid() || caster.isDead()) {
            endSpell();
            return;
        }
        // Up right after the press, and down again just before the ground breaks.
        if (!leapt && currentTicks >= leap && currentTicks < leap + 5 && caster.isOnGround()) {
            leapt = true;
            SafeLanding.grant(caster);
            caster.setVelocity(facing().multiply(leapForward).setY(leapHeight));
        }
        if (leapt && currentTicks >= dive && currentTicks < windup && !caster.isOnGround()) {
            caster.setFallDistance(0);
            caster.setVelocity(caster.getVelocity().multiply(0.5).setY(-1.5));
        }
        if (currentTicks == windup - 5) {
            // The trail of the weapon that comes down. See TelegraphVolume.SWING for the numbers.
            telegraphCone(caster.getLocation(), shockwaveRadius * 1.04, 80, facing()).inner(1.4).volume(TelegraphVolume.SWING).aura()
                    .follow(caster).onlyFor(SkillVfx::availableTo).strike(9).show();
        }
        if (currentTicks == windup - 2) {
            caster.swingMainHand();
            bringDown(3);
        }
        if (currentTicks == windup) stomp();
        if (currentTicks == windup + SEISMIC_TICKS) calm();
    }

    private void stomp() {
        Location center = caster.getLocation();
        Location ground = floor(center);
        if (ground != null && center.getY() - ground.getY() < 4) center = ground.clone();
        center.setRotation(0, 0);
        // Beside the view, as it stays there for a moment.
        Vector front = facing();
        axe.move(center.clone().add(-front.getZ() * 0.8, caster.getHeight(), front.getX() * 0.8));
        HeldBlade stuck = axe;
        after(AXE_STAYS, stuck::remove);
        embers = telegraphCircle(center, shockwaveRadius).aura().color(DULL, GLOW).lasting(SEISMIC_TICKS).timer().show();
        caster.setFallDistance(0);
        float size = (float) shockwaveRadius * 2;
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 1f, size * 1.3f, 12);
        SkillModel.ring(look, center.clone().add(0, 0.9, 0), new Vector(0, 1, 0), THEME, 0.6f, size * 0.8f, 9);
        breakGround(center, 12, 2);
        throwGround(center);
        SkillSound.play(center, "vanguard/quake", 1.8f, 1f);
        for (LivingEntity enemy : enemies(center, shockwaveRadius, shockwaveHeight)) {
            if (!axeHit(enemy, 1)) continue;
            showHit(enemy, new Vector(0, 1, 0), 1.3f, Impact.HUGE);
            if (!BossControl.apply(caster, enemy, bossControlPressure)) throwUp(enemy);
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

    private void throwUp(LivingEntity enemy) {
        boolean player = enemy instanceof Player;
        breakCasts(enemy);
        if (!Spellbook.push(caster, enemy, new Vector(0, player ? playerLaunchSpeed : launchSpeed, 0))) return;
        openings().launched(caster, enemy);
        // A stun would hold players on the ground, and they should fly.
        if (player) return;
        after(FALL_TICKS, () -> {
            if (enemy.isValid() && !enemy.isDead() && caster.isValid()) enemy.addEffect(caster, stun, mobStaggerTicks, 1);
        });
    }

    /** A few small pieces of whatever the ground is made of here. */
    private void throwGround(Location center) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < groundPieces; i++) {
            double angle = Math.PI * 2 * (i + random.nextDouble()) / groundPieces;
            Vector out = new Vector(Math.cos(angle), 0, Math.sin(angle));
            Location at = floor(center.clone().add(out.clone().multiply(shockwaveRadius * random.nextDouble(0.25, 0.85))).add(0, 1, 0));
            Block block = at.clone().subtract(0, 0.1, 0).getBlock();
            Material material = block.getBlockData().getPlacementMaterial();
            if (block.isSolid() && material.isItem() && !material.isAir()) clods.add(new Clod(at, out, material));
        }
    }

    private void calm() {
        shaken.forEach(enemy -> enemy.getTags().remove(SEISMIC_TAG));
        shaken.clear();
        if (embers != null) embers.close();
    }

    /** Flies up in an arc and is gone when it is back on the ground. */
    private class Clod {

        private static final int STEP = 2;
        private static final double FALL = 0.075;

        private final ItemDisplay display;
        private final Vector speed;
        private final Vector axis = Vector.getRandom().subtract(new Vector(0.5, 0.5, 0.5)).add(new Vector(0, 0.01, 0)).normalize();
        private final float size = (float) ThreadLocalRandom.current().nextDouble(0.3, 0.6);
        private final int thrown = currentTicks;

        Clod(Location at, Vector out, Material material) {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            speed = out.clone().multiply(random.nextDouble(0.05, 0.14)).setY(random.nextDouble(0.45, 0.7));
            display = trackVfx(SkillModel.spawn(look, at, THEME, "rock_0", size));
            display.setItemStack(ItemStack.of(material));
            // Ground does not glow.
            display.setBrightness(null);
        }

        /** @return true once it is gone */
        boolean tick() {
            int age = currentTicks - thrown;
            if (age % STEP != 1) return false;
            int next = age + STEP;
            double height = speed.getY() * next - FALL * next * next / 2;
            if (height < -0.3) {
                display.remove();
                return true;
            }
            Vector3f offset = new Vector3f((float) speed.getX() * next, (float) height, (float) speed.getZ() * next);
            SkillModel.pose(display, offset, new Vector3f(size), new Quaternionf().rotationAxis(next * 0.35f, axis.toVector3f()), STEP);
            return false;
        }
    }

    private class Slab {

        private final Location at;
        private final SkillProp rock;
        private final Quaternionf standing;
        private final int raised = currentTicks;
        private Vector way;
        private double left = slabRange;
        private int thrown;

        Slab(Location at, Vector out, int index) {
            this.at = at;
            at.setRotation(0, 0);
            // They look into the crater and lean away from it, each a bit differently.
            Vector front = out.clone().multiply(-1).rotateAroundY(Math.toRadians(index * 67 % 50 - 25));
            standing = new Quaternionf().rotationYXZ((float) Math.atan2(front.getX(), front.getZ()), (float) -Math.toRadians(20), 0);
            rock = model("stomp_slab", at.clone().add(0, 0.9, 0), 1.8 + 0.17 * (index % 3));
            rock.turn(standing);
        }

        void launch(Vector direction) {
            way = direction.clone();
            thrown = currentTicks;
            at.add(0, 0.9, 0);
            rock.play("torn", 4, "fly");
            SkillModel.ring(look, at, way, THEME, 0.5f, 2.6f, 7);
        }

        /** @return true once it is gone */
        boolean tick() {
            int age = currentTicks - raised;
            if (way == null) {
                if (age >= slabTicks - 12) {
                    rock.end();
                    breakGround(at, 3, 0.7f);
                    return true;
                }
                return false;
            }
            Vector before = at.toVector();
            at.add(way.clone().multiply(slabSpeed));
            left -= slabSpeed;
            rock.move(at);
            // Head over heels along its way.
            rock.turn(new Quaternionf().rotationAxis((currentTicks - thrown) * 0.45f, (float) way.getZ(), 0, (float) -way.getX()).mul(standing));
            for (LivingEntity enemy : enemies(at, 1.6, 2)) {
                if (enemy.getBoundingBox().expand(0.7).rayTrace(before, way, slabSpeed) == null && !enemy.getBoundingBox().expand(0.7).contains(before)) continue;
                if (axeHit(enemy, slabDamage)) {
                    showHit(enemy, way, 1.3f, Impact.HEAVY);
                    BossControl.apply(caster, enemy, 15);
                }
                return shatter();
            }
            return (left <= 0 || !at.getBlock().isPassable()) && shatter();
        }

        private boolean shatter() {
            rock.end();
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
