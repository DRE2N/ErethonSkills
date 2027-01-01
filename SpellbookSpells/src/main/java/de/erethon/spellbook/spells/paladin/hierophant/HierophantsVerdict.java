package de.erethon.spellbook.spells.paladin.hierophant;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.SkillField;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A heavy blow that splits the ground ahead. Kindled a wall of fire runs on from it and takes enemies along. */
@Controls(Control.KNOCKBACK)
public class HierophantsVerdict extends HierophantBaseSpell {

    private static final int FLAMES = 7;

    private final double range = data.getDouble("range", 6);
    private final double halfWidth = data.getDouble("halfWidth", 1.1);
    private final int delay = Math.max(3, data.getInt("delayTicks", 8));
    private final double wallRange = data.getDouble("wallRange", 16);
    private final double wallWidth = data.getDouble("wallWidth", 5);
    private final double wallSpeed = Math.max(0.2, data.getDouble("wallSpeed", 0.75));
    private final Set<LivingEntity> struck = new HashSet<>();
    private final List<ItemDisplay> flames = new ArrayList<>();
    private SkillField fire;
    private Location origin;
    private Vector way;
    private Vector side;
    private Telegraph lane;
    private double travelled;

    public HierophantsVerdict(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = delay + 12;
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
        if (kindled) keepAliveTicks = delay + (int) (wallRange / wallSpeed) + 6;
        lane = telegraphLane(origin, way, kindled ? wallRange : range, kindled ? wallWidth : halfWidth * 2).charge(delay).show();
        SkillSound.play(caster, "hierophant/raise", 1f, kindled ? 0.85f : 1f);
        // Lifted off the heels first, so that the blow has weight.
        if (caster.isOnGround()) caster.setVelocity(way.clone().multiply(0.12).setY(0.26));
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (origin == null) return;
        if (currentTicks == delay) {
            strike();
        } else if (currentTicks > delay && kindled) {
            roll();
        }
    }

    private void strike() {
        if (!caster.isValid() || caster.isDead() || caster.getWorld() != origin.getWorld()
                || caster.getLocation().distanceSquared(origin) > 16) {
            endSpell();
            kindled = false;
            return;
        }
        caster.swingMainHand();
        Location front = origin.clone().add(way.clone().multiply(1.8)).add(0, 1.2, 0);
        SkillModel.cut(look, front, way, THEME, "sweep", 5f, 90, 7);
        SkillModel.flash(look, origin.clone().add(0, 0.35, 0).add(way), origin.toVector().add(way.clone().multiply(range)).add(new Vector(0, 0.35, 0)),
                THEME, "beam", 1.4f, 9);
        for (int i = 1; i <= 4; i++) {
            SkillModel.scatter(look, origin.clone().add(way.clone().multiply(range * i / 4)).add(0, 0.2, 0), new Vector(0, 1, 0),
                    THEME, "shard", 4, 1.6, 0.5, 0.7f, 9 + i);
        }
        SkillSound.play(front, "hierophant/verdict", 1.3f, 1f);
        for (LivingEntity enemy : enemies(origin.clone().add(way.clone().multiply(range / 2)), range / 2 + 1.5, 3)) {
            if (!isAhead(enemy, 0, range, halfWidth)) continue;
            if (!hit(enemy, 1, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL, "normalDamage")) continue;
            struck.add(enemy);
            showHit(enemy, new Vector(0, 1, 0), 1.3f);
            BossControl.apply(caster, enemy, 25);
            enemy.addEffect(caster, Spellbook.getEffectData("Weakness"), 40, 1);
        }
        if (!struck.isEmpty()) triggerTraits(struck);
        struck.clear();
        if (!kindled) return;
        for (int i = 0; i < FLAMES; i++) flames.add(trackVfx(SkillModel.spawn(look.shared(), flame(i), THEME, "flame", new Vector3f(0.3f), up())));
        fire = lightsShots(flames);
        SkillSound.play(front, "hierophant/wall", 1.3f, 1f);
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
            for (ItemDisplay flame : flames) {
                SkillModel.scatter(look, flame.getLocation(), way, THEME, "flame", 2, 1.6, 0.8, 1.2f, 9);
                flame.remove();
            }
            kindled = false;
            endSpell();
            return;
        }
        float grown = Math.min(1, (currentTicks - delay) / 5f);
        for (int i = 0; i < FLAMES; i++) {
            float flicker = 1 + 0.2f * (float) Math.sin(currentTicks * 0.9 + i * 1.7);
            SkillVfx.move(flames.get(i), flame(i));
            SkillModel.pose(flames.get(i), new Vector3f(), new Vector3f(2.6f * grown * flicker, 2.2f * grown, 2.2f * grown),
                    SkillVfx.projectileRotation(new Vector(0, 1, 0).subtract(way.clone().multiply(0.35))), 1);
        }
        for (LivingEntity enemy : enemies(middle, wallWidth / 2 + 1.5, 3)) {
            if (struck.contains(enemy) || !isAhead(enemy, before - 0.6, travelled + 0.6, wallWidth / 2)) continue;
            struck.add(enemy);
            if (!hit(enemy, 1, Attribute.ADVANTAGE_MAGICAL, PDamageType.MAGIC, "empoweredDamage")) continue;
            burn(enemy);
            showHit(enemy, way, 1.3f);
            SkillSound.play(enemy, "hierophant/hit", 1f, 1f);
            if (!BossControl.apply(caster, enemy, 35)) {
                Spellbook.push(caster, enemy, way.clone().multiply(enemy instanceof Player ? 0.6 : 0.95).setY(0.25));
            }
        }
    }

    @Override
    protected void cleanup() {
        if (fire != null) fire.close();
        if (lane != null && currentTicks < delay) lane.close();
        super.cleanup();
    }
}
