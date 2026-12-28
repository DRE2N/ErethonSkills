package de.erethon.spellbook.spells.warrior.bladeweaver;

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
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Three turns of the greatsword that move with the caster. The last one hits hardest and throws enemies up.
 * Players get it as the attack after Blade Step.
 */
public class BladeWhirl extends BladeweaverBaseSpell {

    private static final int TURNS = 3;
    private static final float[] TILT = {0.1f, -0.12f, 0.03f};

    private final double whirlRadius = data.getDouble("whirlRadius", 4.0);
    private final double whirlHeight = data.getDouble("whirlHeight", 2.5);
    private final int hitInterval = Math.max(3, data.getInt("hitInterval", 5));
    private final double finisherMultiplier = data.getDouble("finisherMultiplier", 1.6);
    private final double demonRadiusMultiplier = data.getDouble("demonRadiusMultiplier", 1.35);
    private final double baseHealing = data.getDouble("baseHealing", 16);
    private final double healingPowerCoefficient = data.getDouble("healingPowerCoefficient", 0.3);

    private double radius;
    private int turn;
    private boolean healed;
    private ItemDisplay sweep;
    private Telegraph area;

    public BladeWhirl(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = hitInterval * TURNS + 4;
    }

    @Override
    public boolean isActing() {
        return turn < TURNS;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        radius = whirlRadius * (isInDemonForm() ? demonRadiusMultiplier : 1);
        area = telegraphCircle(caster.getLocation(), radius).volume(isInDemonForm() ? TelegraphVolume.FLAMES : TelegraphVolume.BLADES)
                .follow(caster).strike(keepAliveTicks).show();
        turn();
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (turn < TURNS && currentTicks >= turn * hitInterval) turn();
        if (sweep != null && sweep.isValid()) SkillVfx.move(sweep, middle());
    }

    /** Below the eyes, so that the caster looks over the blade. */
    private Location middle() {
        return caster.getLocation().add(0, caster.getHeight() * 0.38, 0);
    }

    private void turn() {
        boolean last = ++turn == TURNS;
        showTurn(last);
        SkillField light = SkillField.around(SkillField.Kind.LIGHT, caster, caster.getLocation());
        if (light != null) light.combine(caster, caster);
        for (LivingEntity target : enemies(caster.getLocation(), radius, whirlHeight)) {
            // The turns share the damage of the skill, so that a full Whirl is as strong as its tooltip says.
            if (!hit(target, (last ? finisherMultiplier : 1) / (TURNS - 1 + finisherMultiplier), null)) continue;
            if (!healed) heal();
            Vector out = target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
            if (out.lengthSquared() > 0.01) out.normalize();
            showHit(target, out.clone().rotateAroundY(-Math.PI / 2).setY(0.2), last ? 1.4f : 0.9f);
            if (last) {
                launch(target, out.multiply(0.25), 0.5, 20);
            } else {
                BossControl.apply(caster, target, 5);
            }
        }
    }

    private void showTurn(boolean last) {
        if (sweep != null) sweep.remove();
        float size = (float) radius * 2.1f;
        // The view decides where the cut begins; it always runs from right to left through the middle of the view.
        float start = (float) Math.toRadians(-caster.getLocation().getYaw()) + turn * 2.1f;
        Quaternionf tilt = new Quaternionf().rotateZ(TILT[turn - 1]).rotateX(TILT[turn - 1] * 0.6f);
        ItemDisplay display = trackVfx(SkillModel.spawn(look, middle(), THEME, "sweep", new Vector3f(size * 0.8f),
                new Quaternionf(tilt).rotateY(start)));
        sweep = display;
        var plugin = Spellbook.getInstance().getImplementer();
        var scheduler = plugin.getServer().getScheduler();
        int half = Math.max(1, hitInterval / 2);
        // Two parts, because a display takes the shorter way around if it is told to turn by more than half a circle.
        trackVfxTask(scheduler.runTaskLater(plugin, () -> SkillModel.pose(display, new Vector3f(),
                new Vector3f(size, size * 0.8f, size), new Quaternionf(tilt).rotateY(start - 2.6f), half), 1));
        trackVfxTask(scheduler.runTaskLater(plugin, () -> SkillModel.pose(display, new Vector3f(),
                new Vector3f(size * 1.06f, 0.01f, size * 1.06f), new Quaternionf(tilt).rotateY(start - 5.2f), half + 1), 1 + half));
        caster.swingMainHand();
        SkillSound.play(caster, last ? "bladeweaver/finisher" : "bladeweaver/whirl", 1f, last ? 1f : 0.95f + 0.12f * turn);
        if (last) {
            SkillModel.ring(look, caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 1f, size * 1.15f, 9);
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
