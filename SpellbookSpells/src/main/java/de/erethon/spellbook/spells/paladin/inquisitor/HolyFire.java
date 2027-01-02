package de.erethon.spellbook.spells.paladin.inquisitor;

import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;

/**
 * A burning crown of thorns that walks with the caster, or with their thrown spear. It burns enemies and heals allies.
 * Each Judgement the caster gives lights one of its thorns. Pressed again the crown is thrown: it closes where it reaches
 * somebody and bursts, harder for every lit thorn. Whoever leaves while it closes gets away.
 */
@AllySupport
@Controls(Control.PULL)
public class HolyFire extends InquisitorBaseSpell implements Recastable {

    private enum State {WALKING, THROWN, CLOSING, OUT}

    static final int THORNS = 8;
    private static final int PULSE = 10;
    private static final int EARLIEST_THROW = 8;
    private static final int LONGEST_THROW = 14;
    private static final int AFTERGLOW = 12;
    /** The model has this radius at size 1. */
    private static final double MODEL_RADIUS = 1.75;

    private final double radius = data.getDouble("radius", 3.5);
    private final double pulseDamage = data.getDouble("pulseDamage", 0.2);
    private final double finalDamage = data.getDouble("finalDamage", 1.0);
    private final double followSpeed = data.getDouble("followSpeed", 1.4);
    private final double baseHealing = data.getDouble("baseHealing", 4);
    private final double healingPowerCoefficient = data.getDouble("healingPowerCoefficient", 0.1);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 0.65);
    private final int closeTicks = Math.max(1, data.getInt("closeTicks", 7));
    private final int weaknessTicks = data.getInt("weaknessTicks", 60);
    private final double throwRange = data.getDouble("throwRange", 14);
    private final double damagePerThorn = data.getDouble("damagePerThorn", 0.1);
    private State state = State.WALKING;
    private Location center;
    private Telegraph ground;
    private SkillProp crown;
    private LivingEntity prey;
    private Location goal;
    private int lit;
    private int since;

    public HolyFire(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = duration * 20 + closeTicks + AFTERGLOW + 4;
    }

    /** The crown takes up every Judgement its caster gives, also on enemies who already have all of it. */
    static void light(LivingEntity caster, LivingEntity from, int stacks) {
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            if (spell instanceof HolyFire fire) fire.light(from, stacks);
        }
    }

    private void light(LivingEntity from, int stacks) {
        if (center == null || state == State.OUT || from.getWorld() != center.getWorld()) return;
        for (int i = 0; i < stacks && lit < THORNS; i++) {
            lit++;
            crown.show("flame_" + lit);
            tell("inquisitor/toll", lit);
            if (i == 0) SkillModel.flash(look, middle(from), thorn(lit).toVector(), THEME, "beam_glow", 0.3f, 7);
            if (lit < THORNS) continue;
            SkillModel.ring(look, center.clone().add(0, 0.6, 0), new Vector(0, 1, 0), THEME, (float) radius * 1.6f, (float) radius * 2.1f, 9);
            SkillSound.playTo(caster, "impact/link", 0.8f, 1.4f);
        }
    }

    private Location thorn(int number) {
        double angle = Math.PI * 2 * number / THORNS;
        return center.clone().add(Math.cos(angle) * radius, 0.8, Math.sin(angle) * radius);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        Location spear = Condemn.spearOf(caster);
        center = feet(spear == null ? caster.getLocation() : spear);
        crown = model("holy_fire_crown", center, radius / MODEL_RADIUS);
        for (int i = 1; i <= THORNS; i++) crown.hide("flame_" + i);
        ground = telegraphCircle(center, radius).lasting(duration * 20L).show();
        caster.swingMainHand();

        SkillSound.play(center, "inquisitor/fire", 1.2f, 1f);
        // It bites at once.
        burn(pulseDamage, true);
        heal(1);
        return true;
    }

    private static Location feet(Location at) {
        Location ground = floor(at);
        Location feet = ground == null || at.getY() - ground.getY() > 3 ? at.clone() : ground.clone();
        feet.setRotation(0, 0);
        return feet;
    }

    @Override
    public boolean recast() {
        if (state == State.OUT || center == null) return false;
        if (state == State.WALKING && currentTicks >= EARLIEST_THROW) hurl();
        return true;
    }

    @Override
    public Recast recastState() {
        if (center == null || state != State.WALKING) return Recast.OVER;
        return currentTicks >= EARLIEST_THROW ? Recast.READY : Recast.SOON;
    }

    private void hurl() {
        prey = aimed(throwRange, 15);
        if (prey == null) {
            Location eye = caster.getEyeLocation();
            RayTraceResult block = eye.getWorld().rayTraceBlocks(eye, eye.getDirection(), throwRange, FluidCollisionMode.NEVER, true);
            goal = feet(block == null ? eye.clone().add(eye.getDirection().multiply(throwRange))
                    : block.getHitPosition().toLocation(eye.getWorld()).subtract(eye.getDirection().multiply(0.4)));
        }
        state = State.THROWN;
        since = currentTicks;
        caster.swingMainHand();
        crown.pose("fly");
        SkillSound.play(caster, "inquisitor/throw", 1f, 0.8f);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (center == null || state == State.OUT) return;
        if (!caster.isValid() || caster.isDead() || caster.getWorld() != center.getWorld()) {
            crown.end();
            endSpell();
            return;
        }
        switch (state) {
            case WALKING -> walk();
            case THROWN -> fly();
            case CLOSING -> {
                if (currentTicks - since >= closeTicks) burst();
            }
            default -> { }
        }
    }

    private void walk() {
        Location spear = Condemn.spearOf(caster);
        moveTo(feet(spear == null || spear.getWorld() != center.getWorld() ? caster.getLocation() : spear), followSpeed);
        if (currentTicks >= duration * 20) {
            close();
            return;
        }
        if (currentTicks % PULSE == 0) burn(pulseDamage, currentTicks % 40 == 0);
        if (currentTicks % 20 == 0) heal(1);
    }

    private void fly() {
        if (prey != null && prey.isValid() && !prey.isDead() && prey.getWorld() == center.getWorld()) goal = feet(prey.getLocation());
        if (goal == null || moveTo(goal, 1.6) || currentTicks - since >= LONGEST_THROW) close();
    }

    /** @return whether it is there */
    private boolean moveTo(Location to, double speed) {
        Vector way = to.toVector().subtract(center.toVector());
        double distance = way.length();
        if (distance > 0.05) center.add(way.multiply(Math.min(1, speed / distance)));
        ground.move(center);
        crown.move(center);
        return distance <= speed;
    }

    /** The thorns bend inwards and drag everyone to the middle. */
    private void close() {
        state = State.CLOSING;
        since = currentTicks;
        keepAliveTicks = currentTicks + closeTicks + AFTERGLOW + 2;
        crown.play("close", closeTicks + 2, "shut");
        ground.close();
        telegraphCircle(center, radius).charge(closeTicks).gather().show();
        SkillSound.play(center, "inquisitor/chains", 1f, 1.2f);
        for (LivingEntity enemy : enemies(center, radius, 2.5)) {
            if (BossControl.apply(caster, enemy, 10)) continue;
            Vector way = center.toVector().subtract(enemy.getLocation().toVector()).setY(0);
            double distance = way.length();
            if (distance > 1) Spellbook.push(caster, enemy, way.multiply(1 / distance).multiply(Math.min(0.5, distance * 0.2)).setY(0.1));
        }
    }

    private void burst() {
        state = State.OUT;
        crown.end();
        boolean all = lit >= THORNS;
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 1f, (float) radius * (1.8f + 0.05f * lit), 9);
        SkillModel.scatter(look, center.clone().add(0, 0.4, 0), new Vector(0, 1, 0), THEME, "tongue", 4 + lit / 2, 2.2, 1, 0.9f + 0.06f * lit, 10);
        SkillSound.play(center, "inquisitor/burst", 1.2f, 1.2f - 0.04f * lit);
        if (all) SkillSound.play(center, "inquisitor/verdict", 0.9f, 1.2f);
        Set<LivingEntity> burnt = new HashSet<>();
        for (LivingEntity enemy : enemies(center, radius, 2.5)) {
            double factor = (finalDamage + damagePerThorn * lit) * (all ? finisher(enemy) : 1);
            if (!lightHit(enemy, factor)) continue;
            burnt.add(enemy);
            judge(enemy, 1);
            Vector out = enemy.getLocation().toVector().subtract(center.toVector()).setY(0);
            showHit(enemy, out.lengthSquared() < 0.05 ? ahead() : out.normalize(), 1.2f, all ? Impact.HUGE : Impact.HEAVY);
            enemy.addEffect(caster, Spellbook.getEffectData("Weakness"), weaknessTicks, 1);
        }
        heal(2);
        if (!burnt.isEmpty()) triggerTraits(burnt, 1);
    }

    private void burn(double factor, boolean judges) {
        for (LivingEntity enemy : enemies(center, radius, 2.5)) {
            if (!lightHit(enemy, factor)) continue;
            if (judges) judge(enemy, 1);
            SkillModel.scatter(look, middle(enemy), new Vector(0, 1, 0), THEME, "tongue", 1, 0.9, 0.5, 0.6f, 8);
        }
    }

    private void heal(double share) {
        double healing = byHealth(baseHealing + healingPowerCoefficient
                * Math.clamp(caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue(), 0, 100)) * share;
        int count = 0;
        for (LivingEntity ally : center.getNearbyLivingEntities(radius, 2.5, radius, this::isAlly)) {
            boolean hurt = ally.getHealth() < ally.getMaxHealth();
            double capped = Math.min(ally.getMaxHealth() * 0.1 * share, healing);
            CombatSourceContext.heal(this, ally, HealingContext.isPlayerCombat(caster, ally) ? capped * playerCombatMultiplier : capped);
            SkillModel.scatter(look, ally.getLocation().add(0, 0.4, 0), new Vector(0, 1, 0), THEME, "star", 3, 1.6, 0.4, 0.3f, 12);
            if (!hurt || ally == caster) continue;
            if (ally instanceof Player) SkillSound.playTo(ally, "inquisitor/heal", 0.35f, 1.3f);
            tell("inquisitor/heal", count++);
        }
    }

    @Override
    protected void cleanup() {
        if (ground != null) ground.close();
        super.cleanup();
    }
}
