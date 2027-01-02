package de.erethon.spellbook.spells.warrior.bladeweaver;

import org.bukkit.inventory.ItemStack;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.spells.warrior.HeldBlade;
import de.erethon.spellbook.combat.Combo;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.combat.SkillField;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Three turns of the greatsword that move with the caster and get faster. The second one pulls enemies in, the last one
 * hits hardest and throws them up. Players get it as the attack after Blade Step.
 */
@Controls({Control.PULL, Control.LAUNCH})
public class BladeWhirl extends BladeweaverBaseSpell {

    private static final int TURNS = 3;
    private static final float HALF_CIRCLE = 2.6f;
    /** Where the bright edge of the cut is. */
    private static final double SWEEP_HEAD = -1.1, GRIP = 0.7;
    private static final float[] TILT = {0.1f, -0.12f, 0.03f};

    private final double whirlRadius = data.getDouble("whirlRadius", 4.0);
    private final double whirlHeight = data.getDouble("whirlHeight", 2.5);
    private final int hitInterval = Math.max(3, data.getInt("hitInterval", 5));
    private final double secondMultiplier = data.getDouble("secondMultiplier", 1.2);
    private final double finisherMultiplier = data.getDouble("finisherMultiplier", 3);
    private final double demonRadiusMultiplier = data.getDouble("demonRadiusMultiplier", 1.35);
    private final double baseHealing = data.getDouble("baseHealing", 16);
    private final double healingPowerCoefficient = data.getDouble("healingPowerCoefficient", 0.3);

    private final double stepSpeed = data.getDouble("stepSpeed", 0.4);
    private final double pullSpeed = data.getDouble("pullSpeed", 0.5);

    /** When the turns begin and the last one ends. The first takes a tick longer than the second. */
    private final int[] begins = {0, hitInterval + 1, hitInterval * 2, hitInterval * 2 + 6};
    private double radius;
    private int turn;
    private boolean healed;
    private ItemDisplay sweep;
    /** The weapon at the front of the cut, or null if the caster holds none. */
    private HeldBlade blade;
    private int turnedAt;
    private float turnStart;
    private Telegraph area;

    public BladeWhirl(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = begins[TURNS];
    }

    @Override
    public boolean isActing() {
        return turn < TURNS;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        radius = whirlRadius * (isInDemonForm() ? demonRadiusMultiplier : 1);
        Telegraph circle = telegraphCircle(caster.getLocation(), radius).follow(caster).strike(keepAliveTicks);
        area = (isInDemonForm() ? circle.volume(TelegraphVolume.FLAMES) : circle).show();
        ItemStack weapon = HeldWeapon.of(caster);
        if (weapon != null) blade = trackVfx(new HeldBlade(look, middle(), weapon, theme(), "greatsword", 0.01, facing(), 0));
        // The speed of a step right before goes on through the first turn.
        if (!Combo.follows(caster, BladeStep.class, 10)) stride(facing(), stepSpeed);
        turn();
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (turn < TURNS && currentTicks >= begins[turn]) turn();
        if (sweep != null && sweep.isValid()) SkillVfx.move(sweep, middle());
        if (blade != null && currentTicks > turnedAt) {
            blade.move(middle());
            swing(currentTicks - turnedAt + 1, 1);
        }
    }

    /** Below the eyes, so that the caster looks over the blade. */
    private Location middle() {
        Location middle = caster.getLocation().add(0, caster.getHeight() * 0.38, 0);
        middle.setRotation(0, 0);
        return middle;
    }

    private void turn() {
        boolean last = ++turn == TURNS;
        showTurn(last);
        // The turns share the damage of the skill, so that a full Whirl is as strong as its tooltip says.
        double share = (last ? finisherMultiplier : turn == 2 ? secondMultiplier : 1) / (1 + secondMultiplier + finisherMultiplier);
        SkillField light = SkillField.around(SkillField.Kind.LIGHT, caster, caster.getLocation());
        if (light != null) light.combine(caster, caster);
        for (LivingEntity target : enemies(caster.getLocation(), radius, whirlHeight)) {
            if (!hit(target, share, null)) continue;
            if (!healed) heal();
            Vector out = target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
            double distance = out.length();
            if (distance > 0.1) out.normalize();
            showHit(target, out.clone().rotateAroundY(-Math.PI / 2).setY(0.2), last ? 1.4f : 0.9f, last ? Impact.HEAVY : Impact.LIGHT);
            boolean flies = openings().isAirborne(target);
            if (last) {
                // Who already flies is held up by the hit.
                if (!flies) launch(target, out.multiply(0.1), 0.6, 20);
            } else if (!BossControl.apply(caster, target, 5) && turn == 2 && distance > 1.8 && !flies) {
                double speed = Math.min(pullSpeed, (distance - 1.6) * 0.35) * (target instanceof Player ? 0.6 : 1);
                Spellbook.push(caster, target, out.multiply(-speed).setY(0.1));
            }
        }
    }

    private int halfTurnTicks() {
        return Math.max(1, (begins[turn] - begins[turn - 1]) / 2);
    }

    /** The weapon keeps up with the cut. See {@link #showTurn} for its two parts. */
    private void swing(int age, int ticks) {
        int half = halfTurnTicks();
        double first = Math.clamp((age - 1) / (double) half, 0, 1), second = Math.clamp((age - 1 - half) / (half + 1.0), 0, 1);
        Quaternionf turned = new Quaternionf().rotateZ(TILT[turn - 1]).rotateX(TILT[turn - 1] * 0.6f)
                .rotateY(turnStart - HALF_CIRCLE * (float) (first + second));
        blade.ride(turned, SWEEP_HEAD, GRIP, Math.max(0.5, (radius * 0.85 - GRIP) / HeldBlade.TIP), ticks);
    }

    private void showTurn(boolean last) {
        if (sweep != null) sweep.remove();
        // The last one is the widest and burns white at its edge.
        float size = (float) radius * (last ? 2.2f : 1.9f);
        // The view decides where the cut begins; it always runs from right to left through the middle of the view.
        float start = (float) Math.toRadians(-caster.getLocation().getYaw()) + turn * 2.1f;
        Quaternionf tilt = new Quaternionf().rotateZ(TILT[turn - 1]).rotateX(TILT[turn - 1] * 0.6f);
        ItemDisplay display = trackVfx(SkillModel.spawn(look, middle(), theme(), last ? "sweep_hot" : "sweep", new Vector3f(size * 0.8f),
                new Quaternionf(tilt).rotateY(start)));
        sweep = display;
        var plugin = Spellbook.getInstance().getImplementer();
        var scheduler = plugin.getServer().getScheduler();
        int half = halfTurnTicks();
        turnedAt = currentTicks;
        turnStart = start;
        if (blade != null) swing(0, 0);
        // Two parts, because a display takes the shorter way around if it is told to turn by more than half a circle.
        trackVfxTask(scheduler.runTaskLater(plugin, () -> SkillModel.pose(display, new Vector3f(),
                new Vector3f(size, size * 0.8f, size), new Quaternionf(tilt).rotateY(start - HALF_CIRCLE), half), 1));
        trackVfxTask(scheduler.runTaskLater(plugin, () -> SkillModel.pose(display, new Vector3f(),
                new Vector3f(size * 1.06f, 0.01f, size * 1.06f), new Quaternionf(tilt).rotateY(start - 2 * HALF_CIRCLE), half + 1), 1 + half));
        caster.swingMainHand();
        SkillSound.play(caster, last ? "bladeweaver/finisher" : "bladeweaver/whirl", 1f, last ? 1f : 0.9f + 0.18f * turn);
        if (last) {
            SkillModel.ring(look, caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), theme(), 1f, size * 1.15f, 9);
        } else if (turn == 2) {
            SkillModel.ring(look, caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), theme(), size, 1.2f, 6);
        }
    }

    private void heal() {
        healed = true;
        double healingPower = Math.clamp(caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue(), 0, 100);
        double healing = Math.min(caster.getMaxHealth() * 0.3, Spellbook.byHealth(caster, baseHealing + healingPowerCoefficient * healingPower));
        caster.heal(HealingContext.isPlayerCombat(caster) ? healing * 0.65 : healing);
    }

    @Override
    protected void cleanup() {
        if (area != null) area.close();
        super.cleanup();
    }
}
