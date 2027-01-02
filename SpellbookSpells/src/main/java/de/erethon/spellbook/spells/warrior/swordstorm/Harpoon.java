package de.erethon.spellbook.spells.warrior.swordstorm;

import org.bukkit.entity.ItemDisplay;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.warrior.swordstorm.DragChain;
import de.erethon.spellbook.traits.warrior.swordstorm.HookedPull;
import de.erethon.spellbook.utils.SafeLanding;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * A hook on a thin line. It bites, and a moment later it tears the enemy to the side the caster looks to by then, or to the
 * caster if they look at the enemy. Thrown in the air or while sneaking it pulls the caster to the enemy instead.
 */
@Controls({Control.PULL, Control.SLOW})
public class Harpoon extends SwordstormBaseSpell {

    private enum Phase { FLIGHT, BITE, REEL, BACK }

    private static final int BACK_TICKS = 4;
    private static final int LONGEST_REEL = 14;
    private static final double HOOK_SIZE = 0.6;
    private static final float SLACK = 0.1f, TAUT = 0.22f;

    private final double range = data.getDouble("range", 8);
    private final double projectileSpeed = Math.max(0.5, data.getDouble("projectileSpeed", 1.5));
    private final int biteTicks = Math.max(1, data.getInt("biteTicks", 3));
    private final double tugSpeed = data.getDouble("tugSpeed", 1.05);
    private final double reelSpeed = data.getDouble("reelSpeed", 1.5);
    private final int slowTicks = data.getInt("slowTicks", 20);

    private Phase phase = Phase.FLIGHT;
    private int since;
    private Vector way;
    private Location hook;
    private double flown;
    private double longest;
    /** Where the hook sits in a wall. */
    private Vector anchor;
    private boolean reels;
    private HookedPull grapple;
    private ItemDisplay line;
    private SkillProp barb;

    public Harpoon(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
        keepAliveTicks = 60;
    }

    @Override
    public boolean isActing() {
        return phase == Phase.REEL;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        grapple = DisciplineTrait.find(caster, HookedPull.class);
        longest = range * (grapple == null ? 1 : grapple.reach());
        way = caster.getEyeLocation().getDirection();
        // The body is thin from afar, so the aim may be a little off.
        LivingEntity close = aimed(longest, 6);
        if (close != null) way = middle(close).subtract(caster.getEyeLocation()).toVector().normalize();
        hook = caster.getEyeLocation().subtract(0, 0.2, 0);
        hook.setRotation(0, 0);
        line = trackVfx(SkillModel.beam(look, hand(), hook.toVector(), THEME, "beam", SLACK));
        barb = model("storm_hook", hook, HOOK_SIZE);
        barb.turn(way);
        caster.swingMainHand();
        SkillSound.play(caster, "swordstorm/cast", 0.9f, 1f);
        fly();
        return true;
    }

    private Location hand() {
        Location hand = caster.getLocation();
        double yaw = Math.toRadians(hand.getYaw());
        return hand.add(-0.35 * Math.cos(yaw), caster.getHeight() * 0.65, -0.35 * Math.sin(yaw));
    }

    private void enter(Phase next) {
        phase = next;
        since = 0;
    }

    @Override
    protected void onTick() {
        super.onTick();
        since++;
        if (target != null && (!target.isValid() || target.isDead() || target.getWorld() != caster.getWorld())) {
            target = null;
            if (phase != Phase.BACK) enter(Phase.BACK);
        }
        switch (phase) {
            case FLIGHT -> fly();
            case BITE -> {
                hook = middle(target);
                if (since >= biteTicks) tug();
            }
            case REEL -> reel();
            case BACK -> {
                if (since >= BACK_TICKS) {
                    endSpell();
                    return;
                }
                hook.add(hand().subtract(hook).toVector().multiply(1.0 / (BACK_TICKS - since + 1)));
            }
        }
        hook.setRotation(0, 0);
        barb.move(hook);
        Vector hand = hand().toVector();
        Vector span = hook.toVector().subtract(hand);
        if (span.lengthSquared() > 0.25) barb.turn(span);
        // It shines when it is tight.
        SkillModel.stretch(line, hand, hook.toVector(), phase == Phase.BITE || phase == Phase.REEL ? TAUT : SLACK);
    }

    private void fly() {
        RayTraceResult hit = hook.getWorld().rayTrace(hook, way, projectileSpeed, FluidCollisionMode.NEVER, true, 0.35,
                entity -> entity instanceof LivingEntity living && Spellbook.canAttack(caster, living));
        flown += projectileSpeed;
        if (hit != null && hit.getHitEntity() instanceof LivingEntity enemy) {
            bite(enemy);
            return;
        }
        if (hit != null) {
            hook = hit.getHitPosition().toLocation(hook.getWorld());
            SkillModel.scatter(look, hook, way.clone().multiply(-1), THEME, "shard", 4, 1, 0.8, 0.3f, 6);
            SkillSound.play(hook, "swordstorm/hook", 0.8f, 1.4f);
            if (grapple == null) {
                enter(Phase.BACK);
                return;
            }
            anchor = hook.toVector();
            barb.play("bite", 5, "held");
            startReel();
            return;
        }
        hook.add(way.clone().multiply(projectileSpeed));
        if (flown >= longest) enter(Phase.BACK);
    }

    private void bite(LivingEntity enemy) {
        DragChain chain = DisciplineTrait.find(caster, DragChain.class);
        if (chain == null && !hurt(enemy)) {
            enter(Phase.BACK);
            return;
        }
        target = enemy;
        hook = middle(enemy);
        barb.play("bite", 5, "held");
        Vector back = hand().subtract(hook).toVector();
        SkillModel.ring(look, hook, back, THEME, 0.3f, 1.8f, 7);
        SkillSound.play(enemy, "swordstorm/hook", 1f, 1f);
        if (chain != null) {
            chain.mark(enemy);
            endSpell();
            return;
        }
        showHit(enemy, back, 0.9f, Impact.LIGHT);
        reels = grapple != null || caster instanceof Player player && (player.isSneaking() || !player.isOnGround());
        if (reels) startReel();
        else enter(Phase.BITE);
    }

    private boolean hurt(LivingEntity enemy) {
        double damage = Spellbook.getVariedAttributeBasedDamage(data, caster, enemy, true, Attribute.ADVANTAGE_PHYSICAL)
                * (grapple == null ? 1 : grapple.factor());
        double before = enemy.getHealth() + enemy.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> enemy.damage(damage, caster, PDamageType.PHYSICAL));
        return enemy.getHealth() + enemy.getAbsorptionAmount() < before;
    }

    /** The line goes tight and the enemy flies to where the caster looks. */
    private void tug() {
        Vector out = target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        double distance = Math.max(0.1, out.length());
        out.normalize();
        Vector view = facing();
        double turned = Math.toDegrees(Math.atan2(view.getX(), view.getZ()) - Math.atan2(out.getX(), out.getZ()));
        turned = Location.normalizeYaw((float) turned);
        Vector pull;
        double speed = tugSpeed;
        if (Math.abs(turned) < 12 || !(caster instanceof Player)) {
            pull = out.clone().multiply(-1);
            speed = Math.min(speed, (distance - 1.8) * 0.28);
        } else {
            // Sideways, and a bit closer.
            pull = new Vector(out.getZ(), 0, -out.getX()).multiply(Math.signum(turned)).subtract(out.clone().multiply(0.35)).normalize();
        }
        caster.swingMainHand();
        SkillSound.play(target, "swordstorm/hook", 1.1f, 0.8f);
        SkillModel.flash(look, hand(), middle(target).toVector(), THEME, "beam_glow", 0.5f, 5);
        if (!BossControl.apply(caster, target, 15)) {
            if (target instanceof Player player) {
                player.setSprinting(false);
                speed *= 0.65;
            }
            boolean flies = openings().isAirborne(target);
            if (speed > 0.05) Spellbook.push(caster, target, pull.multiply(speed).setY(flies ? 0.4 : 0.26));
            target.addEffect(caster, Spellbook.getEffectData("Slow"), slowTicks, 1);
        }
        enter(Phase.BACK);
    }

    private void startReel() {
        enter(Phase.REEL);
        SafeLanding.grant(caster);
        SkillSound.play(caster, "swordstorm/rise", 0.8f, 1.25f);
    }

    private void reel() {
        if (target != null) hook = middle(target);
        Vector goal = target != null ? target.getLocation().toVector() : anchor.clone().subtract(new Vector(0, 0.9, 0));
        Vector to = goal.subtract(caster.getLocation().toVector());
        double distance = to.length();
        double near = target == null ? 1.1 : 1.8 + target.getWidth() / 2;
        if (distance <= near || since > LONGEST_REEL || since > 4 && caster.getVelocity().lengthSquared() < 0.005) {
            // Up a little at the end: over an edge, or into the first cut.
            boolean flies = target != null && openings().isAirborne(target);
            Vector end = caster.getVelocity().multiply(target == null ? 0.35 : 0.15);
            caster.setVelocity(end.setY(target == null ? 0.5 : flies ? 0.3 : 0.12));
            caster.swingMainHand();
            enter(Phase.BACK);
            return;
        }
        Vector speed = to.multiply(Math.min(reelSpeed, 0.5 + distance * 0.3) / distance);
        // From the ground, or the friction would hold the caster back.
        if (since <= 2 && caster.isOnGround()) speed.setY(Math.max(speed.getY(), 0.22));
        caster.setVelocity(speed);
        if (since % 2 == 0) SkillModel.ring(look, caster.getLocation().add(0, 1, 0), speed, THEME, 0.5f, 2, 6);
    }
}
