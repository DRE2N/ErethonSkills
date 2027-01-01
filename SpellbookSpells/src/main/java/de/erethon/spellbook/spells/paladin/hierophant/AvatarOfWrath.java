package de.erethon.spellbook.spells.paladin.hierophant;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.utils.SafeLanding;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;

/**
 * Burning wings lift the caster up. They glide where they look, and pressing the key again dives at the aimed place.
 * The cast makes all other skills ready again. After the impact the wings stay for a while: every skill is kindled
 * for free and weapon hits cut through a group.
 */
@Controls(Control.LAUNCH)
public class AvatarOfWrath extends HierophantBaseSpell implements Recastable, MovementSkill {

    /** The second press counts from here on, so that a double press does not waste the skill. */
    private static final int EARLIEST = 10;
    private enum State {FLIGHT, DIVE, FORM, DONE}

    private static final NamespacedKey KEY = new NamespacedKey("spellbook", "avatar_of_wrath");
    private static final int LONGEST_DIVE = 24;

    private final double flightHeight = data.getDouble("flightHeight", 6);
    private final int flightTicks = data.getInt("flightTicks", 50);
    private final double glideSpeed = data.getDouble("glideSpeed", 0.42);
    private final double diveRange = data.getDouble("diveRange", 24);
    private final double diveSpeed = data.getDouble("diveSpeed", 1.9);
    private final double impactRadius = data.getDouble("impactRadius", 6);
    private final double magicDamageBonus = data.getDouble("magicDamageBonus", 0.25);
    private final double attackRangeBonus = data.getDouble("attackRangeBonus", 1);
    private final double cleaveDamage = data.getDouble("cleaveDamage", 0.15);
    private final double cleaveRange = data.getDouble("cleaveRange", 4);
    private final Set<Attribute> changed = new HashSet<>();
    private State state = State.FLIGHT;
    private double floorY;
    private int since;
    private int lastCleave = -10;
    private Location goal;
    private Telegraph marker;
    private ItemDisplay leftWing;
    private ItemDisplay rightWing;
    private ItemDisplay halo;

    public AvatarOfWrath(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = flightTicks + LONGEST_DIVE + duration * 20;
    }

    /** Whether the caster has landed and carries the wings. */
    static boolean isIn(LivingEntity caster) {
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            if (spell instanceof AvatarOfWrath avatar && avatar.state == State.FORM) return true;
        }
        return false;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        // Every other skill is ready again, so that the free kindled casts can be used.
        caster.getUsedSpells().keySet().removeIf(used -> !used.equals(data));
        floorY = caster.getLocation().getY();
        Location back = back();
        leftWing = trackVfx(SkillModel.spawn(look, back, THEME, "wing_left", new Vector3f(0.4f), new Quaternionf()));
        rightWing = trackVfx(SkillModel.spawn(look, back, THEME, "wing_right", new Vector3f(0.4f), new Quaternionf()));
        halo = trackVfx(SkillModel.spawn(look, back, THEME, "halo", new Vector3f(0.2f), up()));
        marker = telegraphCircle(aimedGround(), impactRadius).lasting(flightTicks + LONGEST_DIVE).show();
        SafeLanding.grant(caster);
        SkillModel.flash(look, caster.getLocation(), caster.getLocation().toVector().add(new Vector(0, 14, 0)), THEME, "beam", 2.4f, 14);
        SkillModel.ring(look, caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 0.8f, 8f, 12);
        SkillModel.scatter(look, caster.getLocation(), new Vector(0, 1, 0), THEME, "flame", 16, 4, 0.9, 1.6f, 13);
        SkillSound.play(caster, "hierophant/avatar", 1.8f, 1f);
        return true;
    }

    private Location back() {
        double yaw = Math.toRadians(caster.getBodyYaw());
        Location back = caster.getLocation().add(Math.sin(yaw) * 0.32, caster.getHeight() * 0.72, -Math.cos(yaw) * 0.32);
        back.setRotation(0, 0);
        return back;
    }

    private Location aimedGround() {
        if (!(caster instanceof Player)) {
            LivingEntity enemy = aimed(diveRange, 180);
            return level(enemy == null ? caster.getLocation() : enemy.getLocation());
        }
        Location eye = caster.getEyeLocation();
        RayTraceResult block = eye.getWorld().rayTraceBlocks(eye, eye.getDirection(), diveRange, FluidCollisionMode.NEVER, true);
        Location at = block == null ? eye.clone().add(eye.getDirection().multiply(diveRange)) : block.getHitPosition().toLocation(eye.getWorld()).add(0, 0.1, 0);
        Location ground = floor(at);
        Location result = ground == null ? at : ground.clone();
        result.setRotation(0, 0);
        return result;
    }

    @Override
    public boolean recast() {
        if (state != State.FLIGHT || halo == null) return state == State.DIVE;
        if (currentTicks >= EARLIEST) dive();
        return true;
    }

    @Override
    public Recast recastState() {
        if (state != State.FLIGHT || halo == null) return Recast.OVER;
        return currentTicks >= EARLIEST ? Recast.READY : Recast.SOON;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (state == State.DONE || halo == null) return;
        if (!caster.isValid() || caster.isDead()) {
            end();
            return;
        }
        switch (state) {
            case FLIGHT -> fly();
            case DIVE -> fall();
            case FORM -> {
                if (currentTicks % 12 == 0) SkillModel.scatter(look, back(), new Vector(0, 1, 0), THEME, "flame", 1, 1, 0.9, 0.7f, 10);
                if (currentTicks - since >= duration * 20) end();
            }
            default -> { }
        }
        if (state != State.DONE) showWings();
    }

    private void fly() {
        marker.move(aimedGround());
        double missing = floorY + flightHeight - caster.getLocation().getY();
        Vector glide = caster.getEyeLocation().getDirection().setY(0);
        if (glide.lengthSquared() > 1.0E-4) glide.normalize().multiply(currentTicks < 8 ? 0.1 : glideSpeed);
        caster.setVelocity(glide.setY(Math.clamp(missing * 0.22, -0.2, 0.95) + 0.05));
        caster.setFallDistance(0);
        boolean sneaks = caster instanceof Player player && player.isSneaking() && currentTicks >= 10;
        if (sneaks || currentTicks >= (caster instanceof Player ? flightTicks : 20)) dive();
    }

    private void dive() {
        state = State.DIVE;
        since = currentTicks;
        goal = aimedGround();
        marker.move(goal);
        SafeLanding.grant(caster);
        SkillModel.ring(look, middle(caster), goal.toVector().subtract(caster.getLocation().toVector()), THEME, 0.6f, 5f, 9);
        SkillSound.play(caster, "hierophant/dive", 1.6f, 1f);
    }

    private void fall() {
        Vector way = goal.toVector().subtract(caster.getLocation().toVector());
        double distance = way.length();
        int ticks = currentTicks - since;
        if (distance < 1.8 || ticks > 2 && caster.isOnGround() || ticks >= LONGEST_DIVE) {
            impact();
            return;
        }
        Location before = middle(caster);
        caster.setFallDistance(0);
        caster.setVelocity(way.multiply(Math.min(diveSpeed, distance) / distance));
        SkillModel.flash(look, before.clone().subtract(caster.getVelocity()), before.toVector(), THEME, "beam_glow", 2.6f, 10);
        SkillModel.scatter(look, before, caster.getVelocity().multiply(-1), THEME, "flame", 2, 1.5, 0.5, 1.1f, 9);
    }

    private void impact() {
        state = State.FORM;
        since = currentTicks;
        keepAliveTicks = currentTicks + duration * 20 + 2;
        caster.setVelocity(new Vector());
        caster.setFallDistance(0);
        marker.close();
        Location center = level(caster.getLocation());
        float size = (float) impactRadius * 2;
        SkillModel.pop(look, center.clone().add(0, 0.8, 0), THEME, "shell", 1f, size * 1.1f, 9);
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 1f, size * 1.4f, 13);
        SkillModel.ring(look, center.clone().add(0, 1.6, 0), new Vector(0, 1, 0), THEME, 1f, size, 9);
        SkillModel.scatter(look, center.clone().add(0, 0.4, 0), new Vector(0, 1, 0), THEME, "flame", 22, 4.5, 1.4, 2f, 14);
        telegraphCircle(center, impactRadius).volume(TelegraphVolume.WAVE).strike(18).show();
        SkillSound.play(center, "hierophant/impact", 2f, 1f);
        Set<LivingEntity> struck = new HashSet<>();
        for (LivingEntity enemy : enemies(center, impactRadius, 4)) {
            if (!lightHit(enemy, 1)) continue;
            struck.add(enemy);
            burn(enemy);
            Vector out = enemy.getLocation().toVector().subtract(center.toVector()).setY(0);
            showHit(enemy, new Vector(0, 1, 0), 1.5f);
            if (BossControl.apply(caster, enemy, 50)) continue;
            if (out.lengthSquared() > 0.01) out.normalize();
            Spellbook.push(caster, enemy, out.multiply(enemy instanceof Player ? 0.35 : 0.5).setY(0.5));
        }
        if (!struck.isEmpty()) triggerTraits(struck);
        modify(Attribute.ADVANTAGE_MAGICAL, magicDamageBonus, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        modify(Attribute.ENTITY_INTERACTION_RANGE, attackRangeBonus, AttributeModifier.Operation.ADD_NUMBER);
    }

    private void modify(Attribute attribute, double amount, AttributeModifier.Operation operation) {
        AttributeInstance instance = caster.getAttribute(attribute);
        if (instance == null) return;
        instance.removeModifier(KEY);
        instance.addTransientModifier(new AttributeModifier(KEY, amount, operation));
        changed.add(attribute);
    }

    private void showWings() {
        double beat = switch (state) {
            case FLIGHT -> Math.sin(currentTicks * 0.55) * 28;
            case DIVE -> -52;
            default -> Math.sin(currentTicks * 0.14) * 9 - 14;
        };
        float grown = Math.min(1, (currentTicks + 1) / 9f);
        float size = (state == State.FORM ? 2.6f : 3.6f) * grown;
        Location back = back();
        float yaw = (float) Math.toRadians(-caster.getBodyYaw());
        // The wings look along +X like all shapes, while a body with yaw 0 looks along +Z.
        Quaternionf forward = new Quaternionf().rotateY(yaw - (float) Math.PI / 2);
        SkillVfx.move(leftWing, back);
        SkillVfx.move(rightWing, back);
        SkillModel.pose(leftWing, new Vector3f(), new Vector3f(size), new Quaternionf(forward).rotateX((float) Math.toRadians(-beat)), 1);
        SkillModel.pose(rightWing, new Vector3f(), new Vector3f(size), new Quaternionf(forward).rotateX((float) Math.toRadians(beat)), 1);
        // Behind the head, so that the caster does not look through it.
        SkillVfx.move(halo, back.add(0, caster.getHeight() * 0.32, 0));
        SkillModel.pose(halo, new Vector3f(), new Vector3f(1.5f * grown), new Quaternionf().rotateY(yaw), 1);
    }

    @Override
    public double onAttack(LivingEntity target, double damage, PDamageType type) {
        if (state == State.FORM && type == PDamageType.PHYSICAL && currentTicks - lastCleave >= 6) {
            lastCleave = currentTicks;
            // A tick later: this is still inside the hit.
            Bukkit.getScheduler().runTask(Spellbook.getInstance().getImplementer(), () -> cleave(target));
        }
        return super.onAttack(target, damage, type);
    }

    private void cleave(LivingEntity target) {
        if (state != State.FORM || !caster.isValid()) return;
        Vector way = facing();
        SkillModel.cut(look, middle(caster).add(way.clone().multiply(1.8)), way, THEME, "sweep", 5f, currentTicks % 2 == 0 ? 18 : -18, 7);
        SkillSound.play(caster, "hierophant/cleave", 0.45f, 1f);
        for (LivingEntity enemy : enemies(caster.getLocation(), cleaveRange, 2.5)) {
            Vector toward = enemy.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
            if (enemy != target && toward.lengthSquared() > 0.5 && toward.angle(way) > Math.toRadians(65)) continue;
            if (lightHit(enemy, cleaveDamage)) burn(enemy);
        }
    }

    private void end() {
        state = State.DONE;
        endSpell();
        SkillModel.scatter(look, back(), null, THEME, "flame", 12, 2, 1, 1.1f, 12);
        SkillSound.play(caster, "hierophant/fade", 1f, 0.8f);
    }

    @Override
    protected void cleanup() {
        state = State.DONE;
        if (marker != null) marker.close();
        for (Attribute attribute : changed) {
            AttributeInstance instance = caster.getAttribute(attribute);
            if (instance != null) instance.removeModifier(KEY);
        }
        changed.clear();
        super.cleanup();
    }
}
