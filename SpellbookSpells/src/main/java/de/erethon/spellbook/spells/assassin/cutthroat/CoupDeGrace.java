package de.erethon.spellbook.spells.assassin.cutthroat;

import org.bukkit.inventory.ItemStack;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.SafeLanding;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookFeedback;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * Leaps at an enemy for a finishing cut, while an iron trap opens under them and bites with the blow. A kill throws the
 * caster up and allows another leap for a moment, several times in a row, each faster and larger.
 */
public class CoupDeGrace extends CutthroatBaseSpell implements Recastable {

    private static final double STRIKE_REACH = 2.6;
    /** How long the jaws of the trap need to close. The blow lands when they meet. */
    private static final int BITE_TICKS = 3;
    private static final int TRAP_STAYS = 12;
    private static final int SINK_TICKS = 12;

    private final int reach = data.getInt("range", 12);
    private final int longestLeap = Math.max(4, data.getInt("leapTicks", 12));
    private final double executionThreshold = data.getDouble("executionThreshold", 0.25);
    private final double executionMultiplier = data.getDouble("executionMultiplier", 1.5);
    private final double woundBonus = data.getDouble("woundBonus", 0.4);
    private final double playerWoundBonus = data.getDouble("playerWoundBonus", 0.2);
    private final int maximumWounds = data.getInt("maximumWounds", 3);
    private final int again = data.getInt("againTicks", 80);
    private final int leaps = data.getInt("leaps", 3);
    private final double killBounce = data.getDouble("killBounce", 0.55);
    private int leapsLeft = leaps;
    private int leapEnd;
    private int waitUntil;
    private boolean leaping;
    /** The key was pressed in the air, so the next leap starts with the kill. */
    private boolean pressed;
    private int biteAt;
    private double lastDistance;
    private double trapScale;
    private float trapYaw;
    private SkillProp trap;
    private SkillProp oldTrap;
    private int oldTrapEnds;
    private Telegraph mark;

    public CoupDeGrace(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = longestLeap + BITE_TICKS + 2;
    }

    @Override
    public boolean isActing() {
        return leaping;
    }

    @Override
    protected boolean onPrecast() {
        target = aimed(reach, 14);
        if (target == null) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET);
            return false;
        }
        return super.onPrecast();
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        leap();
        return true;
    }

    @Override
    public boolean recast() {
        if (leaping) {
            pressed = true;
            return true;
        }
        if (currentTicks >= waitUntil) return false;
        LivingEntity next = aimed(reach, 18);
        if (next == null) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET);
            return true;
        }
        target = next;
        leap();
        return true;
    }

    @Override
    public Recast recastState() {
        if (leaping) return Recast.SOON;
        return currentTicks < waitUntil ? Recast.READY : Recast.OVER;
    }

    private void leap() {
        leaping = true;
        pressed = false;
        waitUntil = 0;
        biteAt = -1;
        lastDistance = Double.MAX_VALUE;
        leapsLeft--;
        leapEnd = currentTicks + longestLeap;
        keepAliveTicks = leapEnd + BITE_TICKS + 2;
        if (mark != null) mark.close();
        trapScale = Math.clamp(Math.max(target.getHeight() / 1.9, target.getWidth() / 0.8), 0.9, 1.6) * (1 + 0.12 * (leaps - 1 - leapsLeft));
        mark = telegraphCircle(target.getLocation(), 1.05 * trapScale).volume(TelegraphVolume.BLOODTIDE).gather()
                .charge(longestLeap).follow(target).show();
        setTrap();
        SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, 0.4f, 2f, 7);
        SkillSound.play(caster, "cutthroat/leap", 1.1f, 1f);
        SafeLanding.grant(caster);
        steer(0);
    }

    private void setTrap() {
        sinkTrap();
        // It faces the caster, so that the jaws close across their view.
        Location place = target.getLocation();
        place.setDirection(caster.getLocation().toVector().subtract(place.toVector()).setY(0.001));
        place.setPitch(0);
        trapYaw = place.getYaw();
        trap = model("blood_trap", place, 0.8 * trapScale);
        // The weapon comes down between the jaws.
        ItemStack weapon = HeldWeapon.of(caster);
        if (weapon == null) trap.hide("blade");
        else trap.wield("blade", weapon, 1.6);
    }

    private void sinkTrap() {
        if (trap == null) return;
        if (oldTrap != null) oldTrap.remove();
        oldTrap = trap;
        trap = null;
        oldTrapEnds = currentTicks + SINK_TICKS;
        oldTrap.play("sink", SINK_TICKS, "gone");
    }

    private void moveTrap() {
        Location place = target.getLocation();
        place.setYaw(trapYaw);
        place.setPitch(0);
        trap.move(place);
    }

    /** Flies in a low arc and follows the enemy, so that only distance, walls and dodges save them. */
    private void steer(int age) {
        Vector way = target.getLocation().toVector().subtract(caster.getLocation().toVector());
        double left = Math.max(0.1, way.length() - target.getWidth() / 2 - 1);
        double pace = Math.min(1.7 + 0.2 * (leaps - 1 - leapsLeft), left / Math.max(1, Math.min(4, longestLeap - age)));
        double lift = age < 3 && way.length() > 4 ? 0.28 : 0;
        caster.setVelocity(way.normalize().multiply(pace).add(new Vector(0, lift, 0)));
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (oldTrap != null && currentTicks >= oldTrapEnds) {
            oldTrap.remove();
            oldTrap = null;
        }
        if (!leaping) {
            // After a kill the spell waits for the next leap, but the trap has done its work.
            if (currentTicks >= biteAt + TRAP_STAYS - 1) sinkTrap();
            return;
        }
        if (!caster.isValid() || !target.isValid() || target.isDead() || target.getWorld() != caster.getWorld()) {
            finish();
            return;
        }
        Location chest = middle(caster);
        SkillModel.flash(look, chest.clone().subtract(caster.getVelocity()), chest.toVector(), THEME, "beam_glow", 1.3f, 7);
        double distance = caster.getLocation().distance(target.getLocation()) - target.getWidth() / 2;
        moveTrap();
        // The jaws start to close early enough to meet in the tick of the blow.
        double closing = Math.max(0, lastDistance - distance);
        lastDistance = distance;
        if (biteAt < 0 && distance - (closing > 100 ? 0 : closing * BITE_TICKS) <= STRIKE_REACH) {
            biteAt = currentTicks;
            trap.play("bite", TRAP_STAYS, "idle");
            mark.close();
            mark = telegraphCircle(target.getLocation(), 1.05 * trapScale).volume(TelegraphVolume.BLOODTIDE).gather()
                    .charge(BITE_TICKS).follow(target).show();
        }
        if (distance <= STRIKE_REACH && currentTicks >= biteAt + BITE_TICKS) {
            finish();
            if (caster.hasLineOfSight(target)) execute();
        } else if (currentTicks >= leapEnd && (biteAt < 0 || currentTicks > biteAt + BITE_TICKS)) {
            finish();
        } else {
            steer(longestLeap - (leapEnd - currentTicks));
        }
    }

    private void finish() {
        leaping = false;
        if (mark != null) mark.close();
        caster.setVelocity(caster.getVelocity().multiply(0.2));
        endSpell();
    }

    private void execute() {
        int wounds = wounds(target);
        double bonus = wounds * Spellbook.getScaledValue(data, caster, target, Attribute.ADVANTAGE_MAGICAL, "bleedingBonus");
        double damage = Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, Attribute.ADVANTAGE_PHYSICAL)
                * (1 + Math.min(maximumWounds, wounds) * (target instanceof Player ? playerWoundBonus : woundBonus)) + bonus;
        if (!(target instanceof Player) && target.getHealth() < target.getMaxHealth() * executionThreshold) damage *= executionMultiplier;
        double before = target.getHealth() + target.getAbsorptionAmount();
        double whole = damage;
        caster.swingMainHand();
        keepAliveTicks = biteAt + TRAP_STAYS - 1;
        Location at = middle(target);
        Vector way = at.toVector().subtract(caster.getEyeLocation().toVector());
        if (way.lengthSquared() < 0.01) way = caster.getLocation().getDirection();
        SkillModel.cut(look, at, way, THEME, "crescent", 3f, 0.8f, 7);
        SkillModel.cut(look, at, way, THEME, "crescent", 3f, -0.8f, 7);
        CombatSourceContext.runSpell(this, () -> target.damage(whole, caster, PDamageType.PHYSICAL));
        if (!target.isDead() && target.getHealth() + target.getAbsorptionAmount() >= before) return;
        // The blade comes from above, so it pins them down and does not push them out of the trap.
        showHit(target, new Vector(0, -1, 0), 1.5f, Impact.HUGE);
        SkillSound.play(at, "cutthroat/execute", 1.3f, 1f);
        triggerTraits(target, 0);
        if (!target.isDead()) {
            BossControl.apply(caster, target, 30);
            return;
        }
        SkillModel.ring(look, at, new Vector(0, 1, 0), THEME, 0.4f, 3.5f, 9);
        SkillModel.scatter(look, at, new Vector(0, 1, 0), THEME, "shard", 12, 1.8, 1.2, 0.6f, 11);
        if (leapsLeft <= 0) return;
        // Up in the air it is easy to pick the next one.
        caster.setVelocity(new Vector(0, killBounce, 0));
        SafeLanding.grant(caster);
        waitUntil = currentTicks + again;
        keepAliveTicks = waitUntil;
        SkillSound.playTo(caster, "cutthroat/ready", 0.9f, 1f);
        mark = telegraphCircle(caster.getLocation(), 1.1).aura().follow(caster).lasting(again).timer().show();
        if (pressed) {
            LivingEntity next = aimed(reach, 18);
            if (next == null) return;
            target = next;
            leap();
        }
    }

    @Override
    protected void cleanup() {
        if (mark != null) mark.close();
        super.cleanup();
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(Spellbook.getScaledValue(data, caster, Attribute.ADVANTAGE_MAGICAL, "bleedingBonus"), VALUE_COLOR));
        placeholderNames.add("bleedingBonus");
        spellAddedPlaceholders.add(Component.text(again / 20.0, VALUE_COLOR));
        placeholderNames.add("againSeconds");
    }
}
