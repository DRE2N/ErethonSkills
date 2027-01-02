package de.erethon.spellbook.spells.paladin.guardian;

import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.paladin.CatchTiming;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.paladin.guardian.HealingGround;
import de.erethon.spellbook.traits.paladin.guardian.OathBond;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;

/**
 * A wave of small shields that runs along the ground and comes back. It heals every ally it passes on both ways and
 * pushes enemies along. Whoever presses again as it arrives catches it, runs faster and throws it once more, quicker
 * than before, up to three times.
 */
@AllySupport
@Controls(Control.KNOCKBACK)
public class WaveOfHealing extends GuardianBaseSpell implements Recastable {

    private static final int MOST_THROWS = 3;
    private static final double ARRIVED = 1.1;
    private static final double STEP_UP = 1.3, STEP_DOWN = 3.5;
    /** Aimed higher than this it leaves the ground. */
    private static final double FLYING = 0.45;
    /** How deep the shields run in the ground, so that the full width does not hide what is behind them. */
    private static final double SUNK = 0.45;

    private final double speed = Math.max(0.3, data.getDouble("speed", 1.1));
    private final double width = data.getDouble("width", 3);
    private final double returnShare = data.getDouble("returnShare", 0.5);
    private final double baseHealing = data.getDouble("baseHealing", 18);
    private final double healingPowerCoefficient = data.getDouble("healingPowerCoefficient", 0.35);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 0.65);
    private final double maximumHealthFraction = data.getDouble("maximumHealthFraction", 0.3);
    private final double throwSpeed = data.getDouble("throwSpeed", 1.25);
    private final double throwHealing = data.getDouble("throwHealing", 0.6);
    private final double push = data.getDouble("push", 0.45);
    private final int speedTicks = data.getInt("speedTicks", 40);
    private final int regenerationTicks = data.getInt("regenerationTicks", 80);
    private final Set<LivingEntity> passed = new HashSet<>();
    private final Set<LivingEntity> healed = new HashSet<>();
    private final OathBond bond = DisciplineTrait.find(caster, OathBond.class);
    private final HealingGround ground = DisciplineTrait.find(caster, HealingGround.class);
    private final CatchTiming timing = new CatchTiming();
    private double whole;
    private double healing;
    private double pace = speed;
    private int thrown;
    private Location wave;
    private Vector way;
    private double left;
    private boolean returning;
    private boolean flying;
    private boolean bonded;
    private int told;
    /** When it lay down at the feet of the caster, or -1. */
    private int arrivedAt = -1;
    private SkillProp model;

    public WaveOfHealing(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = (int) (range / speed) * 2 + 80;
    }

    @Override
    protected boolean onPrecast() {
        return super.onPrecast() && hasEnergy(caster, data);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        double power = Math.clamp(caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue(), 0, 100);
        whole = byHealth(baseHealing + healingPowerCoefficient * power);
        healing = ground == null ? whole : whole * ground.instant();
        heal(caster, healing);
        hurl();
        return true;
    }

    private void hurl() {
        thrown++;
        returning = false;
        arrivedAt = -1;
        passed.clear();
        told = 0;
        left = range;
        keepAliveTicks = currentTicks + (int) (range / speed) * 2 + 80;
        Vector aim = caster.getEyeLocation().getDirection();
        flying = aim.getY() > FLYING;
        way = flying ? aim : ahead();
        wave = caster.getLocation().add(ahead().multiply(0.9));
        if (flying) wave.add(0, 1, 0);
        wave.setRotation(0, 0);
        if (model != null) model.remove();
        model = model("healing_wave", place(), width / 3);
        model.turn(way);
        caster.swingMainHand();
        SkillSound.play(caster, "guardian/wave", 1f, 0.9f + 0.12f * thrown);
        SkillModel.ring(look, wave.clone().add(0, 0.9, 0), way, THEME, 0.4f, 1.8f, 7);
    }

    private Location place() {
        return flying ? wave : wave.clone().subtract(0, SUNK, 0);
    }

    @Override
    public boolean recast() {
        if (model == null) return false;
        if (returning || arrivedAt >= 0) timing.press(currentTicks, arrivedAt >= 0 ? 0 : ticksLeft());
        return true;
    }

    @Override
    public Recast recastState() {
        if (model == null || thrown >= MOST_THROWS) return Recast.OVER;
        return timing.isOpen() && (returning || arrivedAt >= 0) ? Recast.READY : Recast.SOON;
    }

    private double ticksLeft() {
        return (Math.sqrt(wave.distanceSquared(caster.getLocation())) - ARRIVED) / (pace * 1.25);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (model == null) return;
        if (!caster.isValid() || caster.isDead() || caster.getWorld() != wave.getWorld()) {
            finish();
            return;
        }
        if (arrivedAt >= 0) {
            model.move(caster.getLocation().add(ahead().multiply(0.8)).subtract(0, SUNK, 0));
            if (timing.isCaught()) again();
            else if (currentTicks - arrivedAt >= CatchTiming.LATE_TICKS) finish();
            return;
        }
        double step = pace;
        if (returning) {
            // It hurries home, so that running away from it does not cost the heal.
            step *= 1.25;
            Vector home = caster.getLocation().toVector().subtract(wave.toVector());
            left = home.length();
            if (timing.opens(ticksLeft()) && thrown < MOST_THROWS) {
                SkillSound.playTo(caster, "guardian/turn", 0.7f, 1.6f);
                SkillModel.ring(look, caster.getEyeLocation().add(caster.getLocation().getDirection().multiply(2)), caster.getLocation().getDirection(), THEME, 1f, 0.3f, 6);
            }
            if (left <= step + ARRIVED) {
                arrive();
                return;
            }
            way = home.multiply(1 / left);
        }
        move(Math.min(step, left));
        if (returning) return;
        left -= step;
        if (left <= 0) turn();
    }

    private void move(double step) {
        Location before = wave.clone().add(0, 0.5, 0);
        Location next = wave.clone().add(way.clone().multiply(step));
        if (!returning && !flying) {
            next = onGround(next);
            if (next == null) {
                left = 0; // A wall or an edge sends it back
                return;
            }
        } else if (!returning && !next.clone().add(0, 0.6, 0).getBlock().isPassable()) {
            left = 0;
            return;
        }
        wave = next;
        model.move(place());
        model.turn(way.clone().setY(flying ? way.getY() : 0));
        SkillModel.flash(look, before, wave.toVector().add(new Vector(0, 0.5, 0)), THEME, "beam_glow", 0.8f, 6);
        sweep();
    }

    /** It climbs steps and runs down slopes. */
    private static Location onGround(Location at) {
        for (double y = STEP_UP; y >= -STEP_DOWN; y -= 0.25) {
            Location feet = at.clone().add(0, y, 0);
            if (!feet.getBlock().isPassable()) {
                if (y >= STEP_UP) return null;
                Location top = feet.clone();
                top.setY(feet.getBlock().getBoundingBox().getMaxY());
                return top;
            }
        }
        return null;
    }

    private void sweep() {
        for (LivingEntity one : wave.getNearbyLivingEntities(width / 2 + 1, 2.2, width / 2 + 1)) {
            if (one == caster || !isAlly(one) && !Spellbook.canAttack(caster, one) || !passed.add(one)) continue;
            if (isAlly(one)) {
                heal(one, returning ? healing * returnShare : healing);
                if (!returning) give(one, "Regeneration", regenerationTicks, 1);
                tell("guardian/heal", ++told);
                if (!returning && !bonded && bond != null) {
                    bonded = true;
                    bond.bind(one);
                }
            } else if (!BossControl.apply(caster, one, 5)) {
                Spellbook.push(caster, one, way.clone().setY(0).normalize().multiply(one instanceof Player ? push * 0.6 : push).setY(0.14));
                SkillModel.scatter(look, middle(one), way, THEME, "shard", 2, 1, 0.6, 0.3f, 7);
            }
        }
    }

    private void turn() {
        returning = true;
        passed.clear();
        timing.start(currentTicks);
        model.play("turn", 6, "idle");
        SkillModel.ring(look, wave.clone().add(0, 0.9, 0), way, THEME, 0.5f, (float) width, 8);
        SkillSound.play(wave, "guardian/turn", 0.8f, 1f);
        // The ground lies where the wave was sent to, and only once.
        if (ground != null && thrown == 1) ground.spread(wave.clone(), whole);
    }

    private void arrive() {
        arrivedAt = currentTicks;
        returning = false;
        keepAliveTicks = currentTicks + 40;
        heal(caster, healing * returnShare);
        SkillModel.pop(look, middle(caster), THEME, "shell", 1.8f, 0.5f, 6);
        if (timing.isCaught()) again();
        else if (thrown >= MOST_THROWS) finish();
    }

    /** Caught. The last one cannot be thrown again, and its press only gives the speed. */
    private void again() {
        SkillSound.play(caster, "guardian/leap", 0.7f, 1.3f);
        EffectData faster = Spellbook.getEffectData("Speed");
        if (faster != null) caster.addEffect(caster, faster, speedTicks, 1);
        if (thrown >= MOST_THROWS) {
            finish();
            return;
        }
        SkillSound.playTo(caster, "impact/link", 0.8f, 1 + 0.2f * thrown);
        pace *= throwSpeed;
        healing *= throwHealing;
        hurl();
        timing.start(currentTicks);
    }

    private void finish() {
        if (healed.size() > 1 || healed.contains(caster)) triggerTraits(healed);
        model.end();
        model = null;
        endSpell();
    }

    private void heal(LivingEntity target, double amount) {
        healed.add(target);
        double most = HealingContext.isPlayerCombat(caster, target) ? amount * playerCombatMultiplier : amount;
        CombatSourceContext.heal(this, target, Math.min(most, target.getMaxHealth() * maximumHealthFraction));
        showHeal(target);
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(byHealth(baseHealing + healingPowerCoefficient * Math.min(100,
                Math.max(0, caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue()))), ATTR_HEALING_POWER_COLOR));
        placeholderNames.add("baseHeal");
        spellAddedPlaceholders.add(Component.text((int) Math.round(returnShare * 100), VALUE_COLOR));
        placeholderNames.add("returnPercent");
    }
}
