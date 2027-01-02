package de.erethon.spellbook.spells.warrior.vanguard;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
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
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.spells.warrior.HeldBlade;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A wide swing that goes through everyone in front, one after the other, and only shoves them, so that they stay in reach.
 * Pressed again right away the axe comes back the other way, once, and throws them. The last one flies furthest. It hits shaken enemies harder and launches slabs of
 * Groundbreaker.
 */
@Controls(Control.KNOCKBACK)
public class SweepingCleave extends VanguardBaseSpell implements Recastable {

    private static final int DRAW_TICKS = 2;
    /** An axe out of the ground is already moving. */
    private static final int RIPPED_DRAW_TICKS = 1;
    private static final int SWING_TICKS = 4;
    /** The ground takes this long to fall back. */
    private static final int GROUND_TICKS = 12;
    private static final double AXE_SIZE = 1.7;
    private static final int EDGE_ROCKS = 4;

    private final double coneRange = data.getDouble("coneRange", 5);
    private final double coneAngle = data.getDouble("coneAngle", 130);
    private final double coneHeight = data.getDouble("coneHeight", 3);
    private final double minKnockback = data.getDouble("minKnockback", 0.6);
    private final double maxKnockback = data.getDouble("maxKnockback", 1.1);
    private final double firstKnockback = data.getDouble("firstKnockback", 0.3);
    private final double aftershockMultiplier = data.getDouble("aftershockMultiplier", 1.4);
    private final double stepSpeed = data.getDouble("stepSpeed", 0.5);
    private final int backWindow = data.getInt("backWindow", 14);
    private final double backShare = data.getDouble("backShare", 0.6);
    private final double lastKnockback = data.getDouble("lastKnockback", 1.5);

    private int draw = DRAW_TICKS;
    private Vector way;
    private HeldBlade axe;
    /** 1 goes from right to left, -1 comes back. */
    private int turn = 1;
    private boolean swinging;
    private boolean queued;
    private int step;
    private int restSince = -1;
    private final List<LivingEntity> waiting = new ArrayList<>();
    private final Set<LivingEntity> struck = new HashSet<>();

    public SweepingCleave(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = 60;
    }

    @Override
    protected int castTicks() {
        return draw;
    }

    @Override
    public boolean isActing() {
        return swinging || way != null && restSince < 0;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        if (pullAxe()) draw = RIPPED_DRAW_TICKS;
        way = facing();
        axe = trackVfx(new HeldBlade(look, grip(), HeldWeapon.of(caster), THEME, "axe", edge(0).multiply(0.5), AXE_SIZE, edge(0), 0));
        stride(way, stepSpeed);
        SkillSound.play(caster, "vanguard/draw", 0.8f, 0.85f);
        return true;
    }

    private Location grip() {
        Location at = caster.getLocation().add(0, caster.getHeight() * 0.5, 0);
        at.setRotation(0, 0);
        return at;
    }

    /** Where the axe points at that part of the swing. */
    private Vector edge(double done) {
        double half = coneAngle / 2 + 15;
        return way.clone().rotateAroundY(Math.toRadians(turn * (-half + 2 * half * done)));
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (way == null) return;
        axe.move(grip());
        if (!swinging && restSince < 0 && currentTicks >= draw) begin();
        if (swinging) {
            swing();
            return;
        }
        if (restSince < 0) return;
        if (queued && turn == 1) {
            queued = false;
            turn = -1;
            begin();
        } else if (turn == -1 && currentTicks - restSince >= GROUND_TICKS - SWING_TICKS || !(caster instanceof Player) || currentTicks - restSince >= backWindow) {
            endSpell();
        } else if (turn == -1) {
            if (currentTicks == restSince + 3) axe.remove();
        } else if (currentTicks == restSince + 3) {
            // The axe waits on the other side as long as it can come back.
            Vector rest = edge(1);
            axe.pose(rest.clone().multiply(0.4).add(new Vector(0, -0.3, 0)), AXE_SIZE * 0.7, rest.setY(-0.5), 0, 3);
        }
    }

    private void begin() {
        if (!caster.isValid() || caster.isDead()) {
            endSpell();
            return;
        }
        // It follows the view until it starts.
        way = facing();
        swinging = true;
        restSince = -1;
        step = 0;
        struck.clear();
        waiting.clear();
        Location from = caster.getLocation();
        for (LivingEntity enemy : enemies(from, coneRange, coneHeight)) {
            Vector toward = enemy.getLocation().toVector().subtract(from.toVector()).setY(0);
            if (toward.length() <= 0.8 || Math.toDegrees(toward.angle(way)) <= coneAngle / 2) waiting.add(enemy);
        }
        waiting.sort(Comparator.comparingDouble(this::when));
        caster.swingMainHand();
        if (turn == -1) stride(way, stepSpeed);
        telegraphCone(from, coneRange, turn == 1 ? 4 : 176, way).inner(1.2).volume(TelegraphVolume.SWING).aura().follow(caster).onlyFor(SkillVfx::availableTo).strike(9).show();
        SkillSound.play(caster, "vanguard/swing", 1.1f, turn == 1 ? 1f : 1.15f);
        openGround();
        if (WarStomp.launch(caster, way, coneRange + 1.5, coneAngle / 2) > 0) SkillSound.play(caster, "vanguard/slam", 1.2f, 0.85f);
    }

    /** It breaks open behind the axe. Nothing breaks while the caster is in the air. */
    private void openGround() {
        Location at = floor(caster.getLocation());
        if (caster.getLocation().getY() - at.getY() > 1) return;
        telegraphCone(at, coneRange, coneAngle, way).aura().strike(9).show();
        // A few stones jump up at the edge, one after the other as the axe passes.
        for (int i = 0; i < EDGE_ROCKS; i++) {
            double done = (i + 0.5) / EDGE_ROCKS;
            Location edge = at.clone().add(edge(done).multiply(coneRange * 0.85)).add(0, 0.15, 0);
            String rock = "rock_" + i % 3;
            after(1 + (int) (done * SWING_TICKS), () -> SkillModel.scatter(look, edge, new Vector(0, 1, 0), THEME, rock, 1, 1.1, 0.5, 0.5f, 9));
        }
    }

    /** At which part of the swing the axe gets to somebody, from 0 to 1. */
    private double when(LivingEntity enemy) {
        Vector toward = enemy.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        if (toward.lengthSquared() < 0.64) return 0.5;
        double angle = Math.toDegrees(Math.atan2(toward.getX(), toward.getZ()) - Math.atan2(way.getX(), way.getZ()));
        angle = Location.normalizeYaw((float) angle);
        return Math.clamp(0.5 + turn * angle / (coneAngle + 30), 0, 1);
    }

    /** Every blow holds the skill for a moment, so the axe works its way through a crowd. */
    private void swing() {
        double done = Math.min(1, ++step / (double) SWING_TICKS);
        Vector edge = edge(done);
        axe.pose(edge.clone().multiply(0.6), AXE_SIZE * 1.15, edge, 0, 1);
        while (!waiting.isEmpty() && when(waiting.getFirst()) <= done) {
            LivingEntity enemy = waiting.removeFirst();
            if (enemy.isValid() && !enemy.isDead() && enemy.getWorld() == caster.getWorld()) strike(enemy, waiting.isEmpty());
        }
        if (done < 1) return;
        swinging = false;
        restSince = currentTicks;
        if (!struck.isEmpty()) triggerTraits(struck);
    }

    private void strike(LivingEntity enemy, boolean last) {
        boolean shaken = enemy.getTags().remove(WarStomp.SEISMIC_TAG);
        if (!axeHit(enemy, (shaken ? aftershockMultiplier : 1) * (turn == 1 ? 1 : backShare))) return;
        struck.add(enemy);
        Vector aside = new Vector(way.getZ(), 0, -way.getX()).multiply(turn);
        showHit(enemy, aside, last || shaken ? 1.6f : 1.1f, last || shaken ? Impact.HEAVY : Impact.MEDIUM);
        if (shaken) breakGround(enemy.getLocation(), 6, 1);
        SkillSound.play(enemy, "vanguard/hit", 1.1f, last ? 0.8f : 1f);
        if (BossControl.apply(caster, enemy, 20) || openings().isAirborne(enemy)) return;
        if (turn == 1 && caster instanceof Player) {
            Spellbook.push(caster, enemy, aside.subtract(way.clone().multiply(0.2)).normalize().multiply(firstKnockback).setY(0.05));
            return;
        }
        double strength = Spellbook.getGrowingValue(data, caster, enemy, Attribute.ADVANTAGE_PHYSICAL, minKnockback, maxKnockback, "knockbackStrength");
        if (last) strength *= lastKnockback;
        if (enemy instanceof Player) strength *= 0.7;
        Spellbook.push(caster, enemy, aside.add(way.clone().multiply(0.35)).normalize().multiply(strength).setY(last ? 0.32 : 0.2));
    }

    @Override
    public boolean recast() {
        if (!(caster instanceof Player) || turn == -1 || way == null) return false;
        if (restSince >= 0 && currentTicks - restSince >= backWindow) return false;
        if (!queued) Combo.note(caster, getClass());
        queued = true;
        return true;
    }

    @Override
    public Recast recastState() {
        return turn == -1 || queued ? Recast.OVER : restSince >= 0 ? Recast.READY : Recast.SOON;
    }

    @Override
    protected void addSpellPlaceholders() {
        double strength = Spellbook.getGrowingValue(data, caster, null, Attribute.ADVANTAGE_PHYSICAL, minKnockback, maxKnockback, "knockbackStrength");
        spellAddedPlaceholders.add(Component.text(Math.round(strength * 100) / 100.0, VALUE_COLOR));
        placeholderNames.add("knockbackStrength");
    }
}
