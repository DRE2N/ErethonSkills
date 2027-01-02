package de.erethon.spellbook.spells.assassin;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.CombatFeel;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.spells.EnergyUser;
import de.erethon.spellbook.spells.SpellbookBaseSpell;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookFeedback;
import de.erethon.spellbook.utils.Targeted;
import org.bukkit.Input;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Display;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class AssassinBaseSpell extends SpellbookBaseSpell implements Targeted, EnergyUser {

    private static final NamespacedKey FOOTING = new NamespacedKey("spellbook", "assassin_dash");
    /** Dashes run up a whole block, so that the ground does not stop them. */
    private static final AttributeModifier HIGH_STEPS = new AttributeModifier(FOOTING, 0.5, AttributeModifier.Operation.ADD_NUMBER);
    private static final double ON_GROUND = -0.1;

    private final Set<Display> trackedVfxDisplays = new HashSet<>();
    private final Set<BukkitTask> trackedVfxTasks = new HashSet<>();
    private final Set<LivingEntity> passed = new HashSet<>();

    public int duration = data.getInt("duration", 10);
    public int energyCost = data.getInt("energyCost", 0);

    public AssassinBaseSpell(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
    }

    protected <T extends Display> T trackVfx(T display) {
        trackedVfxDisplays.add(display);
        return display;
    }

    protected void trackVfx(Iterable<? extends Display> displays) {
        displays.forEach(trackedVfxDisplays::add);
    }

    protected BukkitTask trackVfxTask(BukkitTask task) {
        trackedVfxTasks.add(task);
        return task;
    }

    /** Where the keys of the caster point, level and of length one, or nothing if they stand still. */
    protected Vector walkInput() {
        if (!(caster instanceof Player player)) return new Vector();
        Input input = player.getCurrentInput();
        Vector forward = forward();
        Vector right = new Vector(-forward.getZ(), 0, forward.getX());
        Vector result = forward.multiply((input.isForward() ? 1 : 0) - (input.isBackward() ? 1 : 0))
                .add(right.multiply((input.isRight() ? 1 : 0) - (input.isLeft() ? 1 : 0)));
        return result.lengthSquared() < 0.01 ? new Vector() : result.normalize();
    }

    /** The way the caster walks, or looks while they stand still. */
    protected Vector walkDirection() {
        Vector input = walkInput();
        return input.isZero() ? forward() : input;
    }

    protected Vector forward() {
        double yaw = Math.toRadians(caster.getLocation().getYaw());
        return new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    /** One tick of a dash: level through the air, and along stairs and slopes on the ground. */
    protected void dash(Vector way, double speed) {
        caster.setVelocity(way.clone().multiply(speed).setY(caster.isOnGround() ? ON_GROUND : 0));
    }

    /** Has to be taken back when the dash is over. The cleanup does it as well. */
    protected void highSteps(boolean high) {
        AttributeInstance step = caster.getAttribute(Attribute.STEP_HEIGHT);
        if (step == null) return;
        if (step.getModifier(FOOTING) != null) step.removeModifier(FOOTING);
        if (high) step.addTransientModifier(HIGH_STEPS);
    }

    /**
     * One tick of a rush at somebody, which stops in front of them.
     *
     * @param stop the gap that stays between both
     * @return whether the caster is there
     */
    protected boolean rush(LivingEntity enemy, double stop, double speed) {
        Vector way = enemy.getLocation().toVector().subtract(caster.getLocation().toVector());
        double gap = way.length() - enemy.getWidth() / 2 - stop;
        if (gap < 0.2) return true;
        boolean level = Math.abs(way.getY()) < 1.2 && caster.isOnGround();
        if (level) way.setY(0);
        if (way.lengthSquared() < 0.01) return true;
        way.normalize().multiply(Math.min(speed, gap));
        caster.setVelocity(level ? way.setY(ON_GROUND) : way);
        return false;
    }

    /** Enemies whose body is in the lane between two places. The whole way of a tick counts, or dashes would jump over them. */
    protected List<LivingEntity> swept(Vector from, Vector to, double width) {
        BoundingBox lane = BoundingBox.of(from, to).expand(width / 2, 0.3, width / 2, width / 2, 2, width / 2);
        List<LivingEntity> found = new ArrayList<>();
        for (LivingEntity enemy : caster.getWorld().getNearbyLivingEntities(to.toLocation(caster.getWorld()), from.distance(to) + width + 1)) {
            if (enemy != caster && !enemy.isDead() && Spellbook.canAttack(caster, enemy) && enemy.getBoundingBox().overlaps(lane)) found.add(enemy);
        }
        return found;
    }

    /** Lets the caster run through somebody until the skill is over. */
    protected void passThrough(LivingEntity enemy) {
        if (passed.add(enemy)) enemy.getCollidableExemptions().add(caster.getUniqueId());
    }

    /** Deals an amount that is already worked out. @return whether the target lost health */
    protected boolean deal(LivingEntity enemy, double damage, PDamageType type) {
        double before = enemy.getHealth() + enemy.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> enemy.damage(damage, caster, type));
        return enemy.getHealth() + enemy.getAbsorptionAmount() < before;
    }

    /**
     * What the damage of a finisher is multiplied with, without using the opening up. Call {@link #finisher} once the blow
     * landed, so that somebody who dodged it stays open.
     */
    protected double opening(LivingEntity enemy) {
        if (!openings().isOffBalance(enemy)) return 1;
        CombatFeel feel = CombatFeel.current();
        return 1 + (enemy instanceof Player ? feel.finisherBonusPlayers() : feel.finisherBonus());
    }

    /** A blow into the air only costs half. */
    protected void missed() {
        caster.addEnergy(energyCost / 2);
    }

    @Override
    protected void cleanup() {
        highSteps(false);
        for (LivingEntity enemy : passed) enemy.getCollidableExemptions().remove(caster.getUniqueId());
        passed.clear();
        trackedVfxTasks.forEach(BukkitTask::cancel);
        trackedVfxTasks.clear();
        trackedVfxDisplays.forEach(display -> {
            if (display != null && display.isValid()) display.remove();
        });
        trackedVfxDisplays.clear();
        cleanupAnimations();
        super.cleanup();
    }

    @Override
    protected boolean onPrecast() {
        return super.onPrecast() && hasEnergy(caster, data);
    }

    @Override
    public boolean onCast() {
        caster.setEnergy(Math.max(0, caster.getEnergy() - energyCost));
        return super.onCast();
    }

    @Override
    public int energyNeeded() {
        return energyCost;
    }

    public boolean hasEnergy(LivingEntity caster, SpellData data) {
        boolean canCast = energyCost <= caster.getEnergy();
        if (Spellbook.getInstance().isDebug()) {
            return true;
        }
        if (!canCast) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_ENERGY);
        }
        return canCast;
    }

}
