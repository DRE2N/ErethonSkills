package de.erethon.spellbook.spells.warrior.swordstorm;

import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Combo;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.warrior.HeldBlade;
import de.erethon.spellbook.utils.SafeLanding;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * A low stance that everyone can read, then an upward cut that stops a cast and throws the target up. Whoever holds jump goes up with them. Sword hits up there are
 * much stronger and hold both, against players only two and by less. The last of them, or a second press, strikes the target down to the ground.
 */
@Controls({Control.LAUNCH, Control.INTERRUPT})
public class RisingCut extends SwordstormBaseSpell implements Recastable {

    /** The first hit up there should come before the blow down. */
    private static final int EARLIEST_SLAM = 5;
    private static final double SLAM_REACH = 7;
    private static final double SWORD_SIZE = 1.3;
    private static final double WIND_RADIUS = 1;

    private final double range = data.getDouble("range", 4.5);
    private final int ticksForFollowUp = data.getInt("ticksForFollowUp", 24);
    private final double launchMin = data.getDouble("upwardLaunchVelocityMin", 0.5);
    private final double launchMax = data.getDouble("upwardLaunchVelocityMax", 0.8);
    private final double followUpMin = data.getDouble("followUpDamageMultiplierMin", 1.5);
    private final double followUpMax = data.getDouble("followUpDamageMultiplierMax", 2);
    private final int followUpHits = Math.max(1, data.getInt("followUpHits", 4));
    private final double slamShare = data.getDouble("slamShare", 0.6);
    private final int windupTicks = Math.max(0, data.getInt("windupTicks", 4));
    private final int playerFollowUpHits = Math.max(1, data.getInt("playerFollowUpHits", 2));
    private final double playerFollowUpMultiplier = data.getDouble("playerFollowUpMultiplier", 1.25);
    private Telegraph warning;
    private int cutAt = -1;
    private boolean launched;
    private boolean slammed;
    private int hits;
    private HeldBlade sword;
    /** Wind on the ground below the target. */
    private Telegraph wind;

    public RisingCut(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
        keepAliveTicks = windupTicks + Math.max(2, ticksForFollowUp);
    }

    @Override
    protected int castTicks() {
        return windupTicks;
    }

    /** Ticks since the cut, which comes after the stance. */
    private int since() {
        return currentTicks - cutAt;
    }

    private int mostHits() {
        return target instanceof Player ? playerFollowUpHits : followUpHits;
    }

    @Override
    protected boolean onPrecast() {
        return super.onPrecast() && (caster instanceof Player || aimed(range, 30) != null);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        if (windupTicks > 0) stance();
        else cut();
        return true;
    }

    /** The sword goes down beside the leg and the ground in front shows how far it will reach. */
    private void stance() {
        warning = telegraphCone(caster.getLocation(), range, 60, facing()).charge(windupTicks).follow(caster).show();
        sword = trackVfx(new HeldBlade(look, hip(), HeldWeapon.of(caster), THEME, "shard", SWORD_SIZE, lowered(0), 0));
        HeldBlade low = sword;
        after(1, () -> low.pose(new Vector(0, -0.25, 0), SWORD_SIZE, lowered(1), 0, Math.max(1, windupTicks - 1)));
        SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, 2.6f, 0.6f, windupTicks + 2);
        SkillSound.play(caster, "swordstorm/slash", 0.9f, 0.7f);
    }

    private Location hip() {
        Vector way = facing();
        Location at = caster.getLocation().add(-way.getZ() * 0.6, caster.getHeight() * 0.45, way.getX() * 0.6);
        at.setRotation(0, 0);
        return at;
    }

    /** From level to down at the side, tip ahead. */
    private Vector lowered(double down) {
        return facing().setY(-0.9 * down);
    }

    private void cut() {
        cutAt = currentTicks;
        if (sword != null) sword.remove();
        target = aimedStep(range, 30);
        Vector way = target == null ? facing() : target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        if (way.lengthSquared() < 0.01) way = facing();
        way.normalize();
        caster.swingMainHand();
        Location at = target == null ? caster.getLocation().add(way.clone().multiply(1.8)).add(0, 1, 0) : middle(target);
        SkillModel.cut(look, at, way, THEME, "sweep", 4f, (float) Math.PI / 2, 7);
        SkillSound.play(caster, "swordstorm/rise", 1f, 1f);
        boolean up = wantsUp();
        if (target == null) {
            // A cut into the air only costs half.
            hasten(caster, data, caster.getCooldownMillis(data) / 2);
            shootUp(at, way);
            if (up) rise(0.75, way.multiply(0.15));
            return;
        }
        if (!hit(target, 1, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL) || target.isDead()) return;
        showHit(target, new Vector(0, 1, 0), 1.3f, Impact.MEDIUM);
        breakCasts(target);
        shootUp(at, way);
        if (BossControl.apply(caster, target, 40)) return;
        double speed = Spellbook.getGrowingValue(data, caster, target, Attribute.ADVANTAGE_MAGICAL, launchMin, launchMax, "upwardLaunchVelocity");
        if (target instanceof Player) speed *= 0.8;
        if (!Spellbook.push(caster, target, new Vector(target.getVelocity().getX() * 0.3, speed, target.getVelocity().getZ() * 0.3))) return;
        if (!openings().isAirborne(target)) openings().launched(caster, target);
        launched = true;
        if (up) {
            double distance = Math.max(0, target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0).length() - 1.6);
            rise(speed * 0.95, way.multiply(Math.min(0.4, distance * 0.12)));
        }
    }

    private void rise(double speed, Vector along) {
        caster.setVelocity(along.setY(speed));
        SafeLanding.grant(caster);
        SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, 0.6f, 2.8f, 8);
    }

    /** The own sword goes up in front of the eyes, and stays over the enemy if it caught one. */
    private void shootUp(Location at, Vector way) {
        at.setRotation(0, 0);
        sword = trackVfx(new HeldBlade(look, at, HeldWeapon.of(caster), THEME, "shard", new Vector(0, -1, 0), SWORD_SIZE, new Vector(0, 1, 0), 0));
        HeldBlade rising = sword;
        if (wind != null) wind.close();
        wind = telegraphCircle(floor(at), WIND_RADIUS).volume(TelegraphVolume.VORTEX).aura().lasting(target == null ? 7 : ticksForFollowUp).show();
        after(1, () -> rising.pose(new Vector(0, 1.6, 0), SWORD_SIZE, new Vector(0, 1, 0).add(way.clone().multiply(0.2)), 1.5, 4));
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (cutAt < 0) {
            if (!caster.isValid() || caster.isDead()) {
                endSpell();
                return;
            }
            sword.move(hip());
            if (currentTicks >= windupTicks) cut();
            return;
        }
        if (!launched) {
            if (since() >= 7 && !slammed) endSpell();
            return;
        }
        if (!target.isValid() || target.isDead() || target.getWorld() != caster.getWorld()
                || since() > EARLIEST_SLAM && !openings().isAirborne(target)) {
            endSpell();
            return;
        }
        if (since() < 5) return;
        Location over = target.getLocation().add(0, target.getHeight(), 0);
        over.setRotation(0, 0);
        sword.move(over);
        wind.move(floor(target.getLocation()));
        // It hangs over them with the tip down, and sinks with every hit.
        double height = HeldBlade.TIP * SWORD_SIZE + 0.15 + 0.9 * (1 - hits / (double) mostHits());
        sword.pose(new Vector(0, height, 0), SWORD_SIZE, new Vector(0, -1, 0), currentTicks * 0.25, 2);
    }

    @Override
    public double onAttack(LivingEntity attacked, double damage, PDamageType type) {
        if (!launched || attacked != target || type != PDamageType.PHYSICAL || since() == 0 || hits >= mostHits()) return super.onAttack(attacked, damage, type);
        damage *= target instanceof Player ? playerFollowUpMultiplier
                : Spellbook.getGrowingValue(data, caster, target, Attribute.ADVANTAGE_PHYSICAL, followUpMin, followUpMax, "followUpDamageMultiplier");
        Vector way = target.getLocation().toVector().subtract(caster.getLocation().toVector()).add(new Vector(0, 0.01, 0));
        hits++;
        SkillModel.ring(look, middle(target), way, THEME, 0.4f, 2.4f + 0.3f * hits, 7);
        SkillModel.cut(look, middle(target), way, THEME, "crescent", 2.6f, hits % 2 == 0 ? 0.8f : -0.8f, 6);
        SkillSound.play(target, "swordstorm/third", 0.9f, 0.8f + 0.15f * hits);
        // The last one goes down. This is still before the damage of the hit.
        if (hits == mostHits()) Bukkit.getScheduler().runTask(Spellbook.getInstance().getImplementer(), this::slam);
        return super.onAttack(attacked, damage, type);
    }

    @Override
    protected void cleanup() {
        if (warning != null) warning.close();
        if (wind != null) wind.close();
        super.cleanup();
    }

    /* The blow down */

    @Override
    public boolean recast() {
        if (cutAt < 0) return true;
        if (!launched || !openings().isAirborne(target)) return false;
        if (since() < EARLIEST_SLAM) return true;
        if (target.getLocation().distanceSquared(caster.getLocation()) > SLAM_REACH * SLAM_REACH) return true;
        Combo.note(caster, getClass());
        slam();
        return true;
    }

    @Override
    public Recast recastState() {
        if (cutAt < 0) return Recast.SOON;
        if (!launched || !openings().isAirborne(target)) return Recast.OVER;
        return since() >= EARLIEST_SLAM ? Recast.READY : Recast.SOON;
    }

    private void slam() {
        if (!launched) return;
        launched = false;
        boolean reached = target.isValid() && !target.isDead() && target.getWorld() == caster.getWorld()
                && target.getLocation().distanceSquared(caster.getLocation()) <= SLAM_REACH * SLAM_REACH;
        if (!reached || !openings().isAirborne(target)) {
            endSpell();
            return;
        }
        caster.swingMainHand();
        wind.close();
        SkillSound.play(caster, "swordstorm/storm", 1f, 0.9f);
        SkillModel.cut(look, middle(target), new Vector(0, -1, 0).add(facing().multiply(0.3)), THEME, "sweep", 3.6f, 0, 6);
        Location ground = floor(target.getLocation());
        SkillModel.flash(look, middle(target).add(0, 1.5, 0), ground.toVector(), THEME, "beam_glow", 1.3f, 6);
        if (hit(target, slamShare * finisher(target), Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL)) SkillSound.play(target, "swordstorm/hit", 1f, 0.7f);
        // The ground gives the impact.
        openings().slam(caster, target, Impact.HEAVY);
        double height = target.getLocation().getY() - ground.getY();
        sword.move(ground);
        sword.pose(new Vector(0, HeldBlade.TIP * SWORD_SIZE - 0.4, 0), SWORD_SIZE, new Vector(0, -1, 0), 0, 2 + (int) Math.min(4, height));
        if (!caster.isOnGround()) {
            caster.setVelocity(facing().multiply(0.1).setY(-0.9));
            SafeLanding.grant(caster);
        }
        keepAliveTicks = currentTicks + 12;
        slammed = true;
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(Math.round(100 * Spellbook.getGrowingValue(data, caster, null, Attribute.ADVANTAGE_PHYSICAL,
                followUpMin, followUpMax, "followUpDamageMultiplier")) / 100.0, ATTR_PHYSICAL_COLOR));
        placeholderNames.add("followUpDamageMultiplier");
    }
}
