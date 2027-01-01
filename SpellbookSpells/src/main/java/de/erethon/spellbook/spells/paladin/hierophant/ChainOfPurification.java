package de.erethon.spellbook.spells.paladin.hierophant;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import org.bukkit.FluidCollisionMode;
import de.erethon.spellbook.combat.SkillField;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.vfx.SkillChain;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.SafeLanding;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

/**
 * Throws a chain that pulls the first enemy to the caster. Kindled it either takes the enemies next to them along, or
 * pulls an aimed ally out of danger and heals them. An ally who sneaks stays where they are. A chain that meets the planted
 * spear of an ally takes hold there, flies on at the closest enemy and pulls to the spear.
 */
@Controls(Control.PULL)
public class ChainOfPurification extends HierophantBaseSpell {

    private static final int PULL_TICKS = 11;

    private final double range = data.getDouble("range", 16);
    private final double speed = Math.max(0.5, data.getDouble("speed", 2));
    private final double pullSpeed = data.getDouble("pullSpeed", 1.15);
    private final double playerPullMultiplier = data.getDouble("playerPullMultiplier", 0.6);
    private final int bonusEnemyCount = data.getInt("bonusEnemyCount", 3);
    private final double bonusRadius = data.getDouble("bonusRadius", 4);
    private final double baseHealing = data.getDouble("baseHealing", 14);
    private final double healingPowerCoefficient = data.getDouble("healingPowerCoefficient", 0.3);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 0.65);
    private final Map<LivingEntity, SkillChain> pulled = new HashMap<>();
    private SkillChain chain;
    private Location head;
    private Vector way;
    private double left;
    private LivingEntity ally;
    private int landedAt = -1;
    private final double relayRange = data.getDouble("relayRange", 10);
    /** The spear the chain is held by, or null while the caster holds it. */
    private Location anchor;
    private SkillChain hold;

    public ChainOfPurification(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = (int) (range / speed) + PULL_TICKS + 8;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        useKindled();
        ally = kindled ? aimedAlly(range, 8) : null;
        if (ally != null) look = look.shared();
        LivingEntity enemy = caster instanceof Player ? null : aimed(range, 60);
        head = hand();
        way = enemy == null ? caster.getEyeLocation().getDirection() : middle(enemy).subtract(head).toVector().normalize();
        left = range;
        chain = new SkillChain(look, caster.getWorld(), THEME, 2f, this::trackVfx);
        caster.swingMainHand();
        SkillModel.ring(look, caster.getEyeLocation().add(way), way, THEME, 0.3f, 2f, 7);
        SkillSound.play(caster, "hierophant/chain", 1f, kindled ? 0.85f : 1f);
        return true;
    }

    private Location hand() {
        Location hand = caster.getLocation().add(0, caster.getHeight() * 0.62, 0);
        hand.setRotation(0, 0);
        return hand;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (chain == null) return;
        if (!caster.isValid() || caster.isDead() || caster.getWorld() != head.getWorld()) {
            end();
            return;
        }
        if (landedAt < 0) fly();
        else pull();
    }

    /** Where the chain pulls to. */
    private Location start() {
        return anchor == null ? hand() : anchor;
    }

    private boolean takeHold(Location before) {
        SkillField.Crossing spear = SkillField.crossed(SkillField.Kind.SPEAR, caster, before, way, speed);
        if (spear == null) return false;
        anchor = spear.place().clone().add(0, 0.5, 0);
        hold = chain;
        hold.span(hand().toVector(), anchor.toVector());
        chain = new SkillChain(look, caster.getWorld(), THEME, 2f, this::trackVfx);
        head = anchor.clone();
        left = relayRange;
        keepAliveTicks = currentTicks + (int) (relayRange / speed) + PULL_TICKS + 8;
        LivingEntity next = enemies(anchor, relayRange, 5).stream().filter(enemy -> isFree(anchor, middle(enemy)))
                .min(Comparator.comparingDouble(enemy -> middle(enemy).distanceSquared(anchor))).orElse(null);
        way = next == null ? way.setY(0) : middle(next).subtract(anchor).toVector();
        way = way.lengthSquared() < 0.01 ? facing() : way.normalize();
        SkillSound.play(anchor, "hierophant/chain_hit", 1f, 1.3f);
        SkillModel.ring(look, anchor, new Vector(0, 1, 0), THEME, 0.4f, 3f, 9);
        spear.field().combine(caster, caster);
        return true;
    }

    private static boolean isFree(Location from, Location to) {
        Vector span = to.toVector().subtract(from.toVector());
        double length = span.length();
        return length < 0.1 || from.getWorld().rayTraceBlocks(from, span.multiply(1 / length), length,
                FluidCollisionMode.NEVER, true) == null;
    }

    private void fly() {
        if (ally != null) {
            if (!ally.isValid() || ally.getWorld() != head.getWorld()) {
                end();
                return;
            }
            way = middle(ally).subtract(head).toVector();
            if (way.length() <= speed + 0.5) {
                caught(ally);
                rescue();
                return;
            }
            way.normalize();
        }
        Location before = head.clone();
        if (ally == null && anchor == null && takeHold(before)) return;
        head.add(way.clone().multiply(speed));
        left -= speed;
        chain.span(start().toVector(), head.toVector());
        if (hold != null) hold.span(hand().toVector(), anchor.toVector());
        if (ally == null) {
            LivingEntity first = enemies(head, 2.5, 3).stream()
                    .filter(enemy -> enemy.getBoundingBox().expand(0.5).contains(before.toVector())
                            || enemy.getBoundingBox().expand(0.5).rayTrace(before.toVector(), way, speed) != null)
                    .min(Comparator.comparingDouble(enemy -> middle(enemy).distanceSquared(before))).orElse(null);
            if (first != null) {
                caught(first);
                bite(first, 50);
                if (kindled) spread(first);
                triggerTraits(pulled.keySet());
                return;
            }
        }
        if (left <= 0 || ally == null && !head.getBlock().isPassable()) {
            SkillModel.scatter(look, head, way.clone().multiply(-1), THEME, "shard", 4, 1, 0.9, 0.3f, 7);
            end();
        }
    }

    private void caught(LivingEntity target) {
        landedAt = currentTicks;
        keepAliveTicks = currentTicks + PULL_TICKS + 2;
        pulled.put(target, chain);
        SkillModel.ring(look, middle(target), way, THEME, 0.3f, 2.2f, 7);
        SkillSound.play(target, "hierophant/chain_hit", 1f, 1f);
    }

    private void bite(LivingEntity enemy, double control) {
        boolean landed = lightHit(enemy, 1);
        if (landed) {
            showHit(enemy, way, 1.1f);
            if (kindled) burn(enemy);
        }
        if (!landed || BossControl.apply(caster, enemy, control)) {
            SkillChain held = pulled.remove(enemy);
            if (held != null) held.remove();
        }
    }

    private void spread(LivingEntity first) {
        enemies(first.getLocation(), bonusRadius, 3).stream().filter(enemy -> enemy != first)
                .sorted(Comparator.comparingDouble(enemy -> enemy.getLocation().distanceSquared(first.getLocation())))
                .limit(bonusEnemyCount).toList().forEach(enemy -> {
                    SkillModel.flash(look, middle(first), middle(enemy).toVector(), THEME, "beam_twist", 0.4f, 8);
                    pulled.put(enemy, new SkillChain(look, caster.getWorld(), THEME, 2f, this::trackVfx));
                    bite(enemy, 20);
                });
    }

    private double healing() {
        return Spellbook.byHealth(caster, baseHealing + healingPowerCoefficient * Math.clamp(caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue(), 0, 100));
    }

    private void rescue() {
        double healing = Math.min(ally.getMaxHealth() * 0.25, healing());
        CombatSourceContext.heal(this, ally, HealingContext.isPlayerCombat(caster, ally) ? healing * playerCombatMultiplier : healing);
        showHeal(ally);
        SkillSound.play(ally, "hierophant/heal", 0.9f, 1f);
        SafeLanding.grant(ally);
        triggerTraits(ally);
        if (ally instanceof Player player && player.isSneaking()) end();
    }

    private void pull() {
        boolean over = currentTicks - landedAt >= PULL_TICKS;
        Location goal = anchor == null ? caster.getLocation() : anchor;
        if (hold != null) hold.span(hand().toVector(), anchor.toVector());
        pulled.entrySet().removeIf(entry -> {
            LivingEntity target = entry.getKey();
            Vector home = goal.toVector().subtract(target.getLocation().toVector());
            double distance = home.length();
            if (over || !target.isValid() || target.isDead() || target.getWorld() != caster.getWorld() || distance < 2.4) {
                if (target.isValid() && !over && (target == ally || Spellbook.canHinder(caster, target))) target.setVelocity(target.getVelocity().multiply(0.2));
                entry.getValue().remove();
                return true;
            }
            entry.getValue().span(start().toVector(), middle(target).toVector());
            double strength = Math.min(pullSpeed, distance * 0.4) * (target instanceof Player && target != ally ? playerPullMultiplier : 1);
            Vector pull = home.normalize().multiply(strength).setY(Math.clamp(home.getY() * strength, -0.3, 0.6) + 0.12);
            // The ally asked for it. Everyone else is only pulled if the caster may hinder them.
            if (target == ally) target.setVelocity(pull);
            else Spellbook.push(caster, target, pull);
            return false;
        });
        if (pulled.isEmpty()) end();
    }

    private void end() {
        chain.remove();
        if (hold != null) hold.remove();
        pulled.values().forEach(SkillChain::remove);
        pulled.clear();
        chain = null;
        endSpell();
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(healing(), ATTR_HEALING_POWER_COLOR));
        placeholderNames.add("allyHeal");
    }
}
