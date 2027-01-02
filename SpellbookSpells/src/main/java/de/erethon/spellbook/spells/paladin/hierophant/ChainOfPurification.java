package de.erethon.spellbook.spells.paladin.hierophant;

import java.util.Set;
import java.util.List;
import java.util.HashSet;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.combat.Combo;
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
 * Throws a chain that tears the first enemy to the outer edge of the glaive, where hits count most. Pressed again it
 * swings them to where the caster looks. Whoever is too heavy pulls the caster instead. Kindled it either takes the
 * enemies next to them along, or pulls an aimed ally out of danger and heals them. An ally who sneaks stays where they
 * are. A chain that meets the planted spear of an ally takes hold there, flies on at the closest enemy and pulls to it.
 */
@Controls(Control.PULL)
public class ChainOfPurification extends HierophantBaseSpell implements Recastable {

    private static final int PULL_TICKS = 13;
    /** The chain tightens first, then it tears. */
    private static final int TIGHT_TICKS = 2;
    private static final int SWING_TICKS = 6;
    private static final double ALLY_STOP = 2.4;
    private static final double ALLY_DEGREES = 4;

    private final double range = data.getDouble("range", 16);
    private final double speed = Math.max(0.5, data.getDouble("speed", 2));
    private final double pullSpeed = data.getDouble("pullSpeed", 1.15);
    private final double playerPullMultiplier = data.getDouble("playerPullMultiplier", 0.6);
    private final int bonusEnemyCount = data.getInt("bonusEnemyCount", 3);
    private final double bonusRadius = data.getDouble("bonusRadius", 4);
    private final double baseHealing = data.getDouble("baseHealing", 14);
    private final double healingPowerCoefficient = data.getDouble("healingPowerCoefficient", 0.3);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 0.65);
    private final double edgeDistance = data.getDouble("edgeDistance", 3.1);
    private final double swing = data.getDouble("swing", 1);
    private final double missShare = data.getDouble("missShare", 0.5);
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
    private SkillProp censer;
    /** A boss that the caster is pulled to. */
    private LivingEntity heavy;
    private int swungAt = -1;
    private Vector swingWay;
    private final Set<LivingEntity> swung = new HashSet<>();

    public ChainOfPurification(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = (int) (range / speed) + PULL_TICKS + SWING_TICKS + 8;
    }

    @Override
    protected boolean catchesFire() {
        return chain != null && ally == null && swungAt < 0;
    }

    @Override
    protected void ignite() {
        super.ignite();
        censer.show("fire");
        if (landedAt < 0) return;
        List.copyOf(pulled.keySet()).forEach(this::burn);
        pulled.keySet().stream().findFirst().ifPresent(this::spread);
    }

    /** Only enemies can be swung, and only while the chain still holds them. */
    @Override
    public boolean recast() {
        if (chain == null || swungAt >= 0) return false;
        if (landedAt >= 0 && ally == null && anchor == null && !pulled.isEmpty() && currentTicks - landedAt >= TIGHT_TICKS) hurl();
        return true;
    }

    @Override
    public Recast recastState() {
        if (chain == null || swungAt >= 0 || ally != null || landedAt >= 0 && pulled.isEmpty()) return Recast.OVER;
        return landedAt >= 0 && anchor == null ? Recast.READY : Recast.SOON;
    }

    private void hurl() {
        swungAt = currentTicks;
        keepAliveTicks = currentTicks + SWING_TICKS + 2;
        swingWay = caster.getEyeLocation().getDirection();
        swingWay.setY(0);
        swingWay = swingWay.lengthSquared() < 0.01 ? facing() : swingWay.normalize();
        caster.swingMainHand();
        SkillSound.play(caster, "hierophant/cleave", 1f, 0.9f);
        SkillModel.cut(look, middle(caster).add(swingWay.clone().multiply(1.6)), swingWay, THEME, "slash", 3.8f, 0, 7);
    }

    private void swing() {
        boolean over = currentTicks - swungAt >= SWING_TICKS;
        pulled.entrySet().removeIf(entry -> {
            LivingEntity target = entry.getKey();
            if (over || !target.isValid() || target.isDead() || target.getWorld() != caster.getWorld()) {
                entry.getValue().remove();
                return true;
            }
            entry.getValue().span(hand().toVector(), middle(target).toVector());
            censer.move(middle(target));
            Spellbook.push(caster, target, swingWay.clone().multiply(target instanceof Player ? swing * playerPullMultiplier : swing).setY(0.12));
            // Whoever gets in the way, or the wall behind them, ends it.
            Location ahead = middle(target).add(swingWay.clone().multiply(target.getWidth() / 2 + 0.5));
            boolean crash = !ahead.getBlock().isPassable();
            for (LivingEntity other : enemies(target.getLocation(), 1.1, 2)) {
                if (other == target || pulled.containsKey(other) || !swung.add(other)) continue;
                crash = true;
                openings().throwOff(caster, other);
                if (!BossControl.apply(caster, other, 20)) Spellbook.push(caster, other, swingWay.clone().multiply(0.6).setY(0.25));
            }
            if (!crash) return false;
            openings().throwOff(caster, target);
            SkillSound.play(target, "hierophant/impact", 0.8f, 1.2f);
            SkillModel.ring(look, middle(target), swingWay, THEME, 0.4f, 2.6f, 8);
            entry.getValue().remove();
            return true;
        });
        if (pulled.isEmpty()) end();
    }

    /** The chain holds, so the caster flies. Sneaking lets go. */
    private void ride() {
        Vector way = heavy.getLocation().toVector().subtract(caster.getLocation().toVector());
        double distance = way.length() - heavy.getWidth() / 2;
        boolean sneaks = caster instanceof Player player && player.isSneaking();
        if (sneaks || !heavy.isValid() || heavy.isDead() || heavy.getWorld() != caster.getWorld() || distance < edgeDistance
                || currentTicks - landedAt >= PULL_TICKS) {
            caster.setVelocity(caster.getVelocity().multiply(0.3));
            end();
            return;
        }
        chain.span(hand().toVector(), middle(heavy).toVector());
        caster.setVelocity(way.normalize().multiply(Math.min(pullSpeed * 1.1, distance * 0.35)).add(new Vector(0, 0.1, 0)));
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        useKindled();
        ally = kindled ? clearlyAimedAlly() : null;
        if (ally != null) look = look.shared();
        LivingEntity enemy = caster instanceof Player ? null : aimed(range, 60);
        head = hand();
        way = enemy == null ? caster.getEyeLocation().getDirection() : middle(enemy).subtract(head).toVector().normalize();
        left = range;
        chain = new SkillChain(look, caster.getWorld(), THEME, 2f, this::trackVfx);
        censer = model("purification_censer", head, 0.85);
        censer.turn(way);
        if (!kindled) censer.hide("fire");
        caster.swingMainHand();

        SkillSound.play(caster, "hierophant/chain", 1f, kindled ? 0.85f : 1f);
        return true;
    }

    /** In a melee allies stand close to the enemies, so only one right in the crosshair is meant. */
    private LivingEntity clearlyAimedAlly() {
        LivingEntity friend = aimedAlly(range, ALLY_DEGREES);
        LivingEntity enemy = friend == null ? null : aimed(range, ALLY_DEGREES);
        return enemy != null && offCrosshair(enemy) <= offCrosshair(friend) ? null : friend;
    }

    private double offCrosshair(LivingEntity one) {
        Location eye = caster.getEyeLocation();
        return eye.getDirection().angle(middle(one).subtract(eye).toVector());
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
        else if (heavy != null) ride();
        else if (swungAt >= 0) swing();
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
        censer.move(head);
        censer.turn(way);
        if (kindled && currentTicks % 2 == 0) SkillModel.scatter(look, before, way.clone().multiply(-1), THEME, "tongue", 1, 0.8, 0.3, 0.6f, 7);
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
            SkillSound.play(head, "hierophant/chain_hit", 0.4f, 1.5f);
            // A miss is annoying enough.
            hasten(caster, data, Math.round(caster.getCooldownMillis(data) * missShare));
            end();
        }
    }

    private void caught(LivingEntity target) {
        landedAt = currentTicks;
        keepAliveTicks = currentTicks + PULL_TICKS + 2;
        censer.move(middle(target));
        censer.play("bite", 6, "held");
        pulled.put(target, chain);
        SkillModel.ring(look, middle(target), way, THEME, 0.3f, 1.7f, 7);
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
            boolean first = held == chain;
            if (landed && first && anchor == null && caster instanceof Player && !enemy.isDead()) {
                heavy = enemy;
                SafeLanding.grant(caster);
                return;
            }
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
        return byHealth(baseHealing + healingPowerCoefficient * Math.clamp(caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue(), 0, 100));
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
        boolean tight = currentTicks - landedAt < TIGHT_TICKS;
        if (!over) Combo.note(caster, getClass()); // What follows the pull counts from its end
        Location goal = anchor == null ? caster.getLocation() : anchor;
        if (hold != null) hold.span(hand().toVector(), anchor.toVector());
        pulled.entrySet().removeIf(entry -> {
            LivingEntity target = entry.getKey();
            Vector home = goal.toVector().subtract(target.getLocation().toVector());
            double distance = home.length();
            if (over || !target.isValid() || target.isDead() || target.getWorld() != caster.getWorld() || distance < (target == ally || anchor != null ? ALLY_STOP : edgeDistance + target.getWidth() / 2)) {
                if (target.isValid() && !over) {
                    Vector slower = target.getVelocity().multiply(0.2);
                    if (target == ally) target.setVelocity(slower);
                    else Spellbook.push(caster, target, slower);
                }
                entry.getValue().remove();
                return true;
            }
            entry.getValue().span(start().toVector(), middle(target).toVector());
            censer.move(middle(target));
            if (tight) return false;
            double strength = Math.min(pullSpeed, distance * 0.35) * (target instanceof Player && target != ally ? playerPullMultiplier : 1);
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
        censer.end();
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
