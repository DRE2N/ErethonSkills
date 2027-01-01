package de.erethon.spellbook.spells.paladin.inquisitor;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import java.util.List;
import de.erethon.spellbook.combat.SkillField;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;

/**
 * Throws a spear of light through everyone on its way. It sticks where it lands until the key is pressed again, then it
 * flies back, hits everyone on that way too and drags them along. Smite and Holy Fire can use it while it is out.
 */
@Controls(Control.PULL)
public class Condemn extends InquisitorBaseSpell implements Recastable {

    private enum State {FLYING, STUCK, RETURNING, DONE}

    private static final float LENGTH = 2.8f;

    private final double range = data.getDouble("range", 18);
    private final double speed = Math.max(0.5, data.getDouble("speed", 2.2));
    private final double width = data.getDouble("width", 1.1);
    private final int stayTicks = data.getInt("stayTicks", 100);
    private final double drag = data.getDouble("drag", 0.7);
    private final Set<LivingEntity> hit = new HashSet<>();
    private State state = State.FLYING;
    private Location spear;
    private Vector way;
    private double left;
    private int stuckSince;
    private ItemDisplay display;
    private SkillField hold;

    public Condemn(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = (int) (range / speed) + stayTicks + 80;
    }

    /** Where the caster's thrown spear is, or null while they hold it. */
    static Location spearOf(LivingEntity caster) {
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            if (spell instanceof Condemn condemn && condemn.spear != null && condemn.state != State.DONE) return condemn.spear.clone();
        }
        return null;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        LivingEntity enemy = caster instanceof Player ? null : aimed(range, 60);
        spear = caster.getEyeLocation().add(0, -0.2, 0);
        way = enemy == null ? caster.getEyeLocation().getDirection() : middle(enemy).subtract(spear).toVector().normalize();
        spear.setRotation(0, 0);
        RayTraceResult wall = spear.getWorld().rayTraceBlocks(spear, way, range, FluidCollisionMode.NEVER, true);
        left = wall == null ? range : Math.max(0.2, wall.getHitPosition().distance(spear.toVector()) - 0.3);
        display = trackVfx(SkillModel.spawn(look.shared(), spear, THEME, "spear", new Vector3f(LENGTH), SkillVfx.projectileRotation(way)));
        caster.swingMainHand();
        SkillModel.ring(look, spear.clone().add(way), way, THEME, 0.3f, 2.4f, 7);
        SkillSound.play(caster, "inquisitor/throw", 1f, 1f);
        return true;
    }

    @Override
    public boolean recast() {
        if (state == State.DONE || spear == null) return false;
        if (state != State.RETURNING) callBack();
        return true;
    }

    @Override
    public Recast recastState() {
        return spear == null || state == State.RETURNING || state == State.DONE ? Recast.OVER : Recast.READY;
    }

    private void callBack() {
        state = State.RETURNING;
        hit.clear();
        keepAliveTicks = currentTicks + 60;
        SkillSound.play(caster, "inquisitor/recall", 1f, 1f);
        SkillModel.ring(look, spear, new Vector(0, 1, 0), THEME, 0.4f, 2.6f, 7);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (state == State.DONE || spear == null) return;
        if (!caster.isValid() || caster.isDead() || caster.getWorld() != spear.getWorld()) {
            end();
            return;
        }
        switch (state) {
            case FLYING -> {
                double step = Math.min(speed, left);
                fly(step);
                left -= step;
                if (left <= 0.01) stick();
            }
            case STUCK -> {
                if (currentTicks - stuckSince >= (caster instanceof Player ? stayTicks : 8)) callBack();
            }
            case RETURNING -> {
                Vector home = middle(caster).subtract(spear).toVector();
                double distance = home.length();
                if (distance <= speed + 0.6 || currentTicks >= keepAliveTicks - 1) {
                    caught();
                    return;
                }
                way = home.multiply(1 / distance);
                fly(speed * 1.15);
            }
            default -> { }
        }
    }

    private void fly(double step) {
        Location before = spear.clone();
        spear.add(way.clone().multiply(step));
        SkillVfx.move(display, spear);
        SkillModel.pose(display, new Vector3f(), new Vector3f(LENGTH), SkillVfx.projectileRotation(way).rotateX(currentTicks * 0.8f), 1);
        SkillModel.flash(look, before, spear.toVector(), THEME, "beam_glow", 0.7f, 8);
        boolean back = state == State.RETURNING;
        for (LivingEntity enemy : enemies(before.clone().add(spear).multiply(0.5), step / 2 + width + 1, step / 2 + 2.5)) {
            // Its box, widened by the spear, has to be crossed by this step.
            var box = enemy.getBoundingBox().expand(width / 2);
            if (hit.contains(enemy) || !box.contains(before.toVector()) && box.rayTrace(before.toVector(), way, step) == null) continue;
            hit.add(enemy);
            if (!lightHit(enemy, 1)) continue;
            judge(enemy, 1);
            showHit(enemy, way, 1.2f);
            SkillSound.play(enemy, "inquisitor/hit", 1f, back ? 0.85f : 1.1f);
            if (!BossControl.apply(caster, enemy, 15) && back) {
                double strength = enemy instanceof Player ? drag * 0.6 : drag;
                Spellbook.push(caster, enemy, way.clone().setY(0).multiply(strength).setY(0.2));
            }
        }
    }

    private void stick() {
        state = State.STUCK;
        hold = SkillField.open(SkillField.Kind.SPEAR, caster, THEME, 1.6,
                () -> state == State.STUCK ? List.of(spear.clone()) : List.of(), thrower -> { });
        stuckSince = currentTicks;
        // In the air it drops to the ground, so that it can be seen and used there.
        Location ground = floor(spear);
        if (ground != null && spear.getY() - ground.getY() < 12) spear = ground.clone().add(0, LENGTH * 0.35, 0);
        spear.setRotation(0, 0);
        SkillVfx.move(display, spear);
        Vector leaning = way.clone().setY(0).multiply(0.35).add(new Vector(0, -1, 0));
        SkillModel.pose(display, new Vector3f(), new Vector3f(LENGTH), SkillVfx.projectileRotation(leaning), 2);
        SkillModel.ring(look, spear, new Vector(0, 1, 0), THEME, 0.3f, 2.8f, 9);
        SkillModel.scatter(look, spear, new Vector(0, 1, 0), THEME, "shard", 6, 1.4, 0.8, 0.4f, 9);
        SkillSound.play(spear, "inquisitor/stick", 1f, 1f);
    }

    private void caught() {
        SkillModel.ring(look, middle(caster), way, THEME, 1.8f, 0.3f, 6);
        SkillSound.play(caster, "inquisitor/catch", 0.9f, 1f);
        caster.swingMainHand();
        if (!hit.isEmpty()) triggerTraits(hit);
        end();
    }

    private void end() {
        state = State.DONE;
        display.remove();
        endSpell();
    }

    @Override
    protected void cleanup() {
        if (hold != null) hold.close();
        super.cleanup();
    }
}
