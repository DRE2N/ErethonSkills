package de.erethon.spellbook.spells.assassin.cutthroat;

import de.erethon.spellbook.spells.vfx.DashLine;
import de.erethon.spellbook.spells.vfx.FlatSign;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Combo;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.assassin.cutthroat.CutthroatBasicAttack;
import de.erethon.spellbook.traits.assassin.cutthroat.OpenCut;
import de.erethon.spellbook.traits.assassin.cutthroat.ShadowReturn;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Cuts through everyone in a short lane the way the caster walks. The Wounds open when the dash stops, one right after the
 * other. Pressing again while walking another way turns the dash once for free. A kill makes the next one free.
 */
public class BladeDash extends CutthroatBaseSpell implements MovementSkill, Recastable {

    /** The first tick is the fastest. */
    private static final double BURST = 1.3;
    /** The client of the caster is a few ticks behind, so the dash waits until they arrived. */
    private static final int LONGEST_STOP = 4;
    private static final double TURN_DEGREES = 35;
    /** How high the line behind the caster runs. */
    private static final Vector LINE = new Vector(0, 0.7, 0);

    private final double distance = data.getDouble("distance", 6);
    private final double speed = Math.max(0.3, data.getDouble("speedMultiplier", 1.4));
    private final double width = data.getDouble("damageWidth", 1.4);
    private final double energyPerTarget = data.getDouble("energyPerTarget", 5);
    private final int maximumEnergyReturn = data.getInt("maximumEnergyReturn", 20);
    private final int woundDurationMin = data.getInt("woundDurationMin", 5) * 20;
    private final int woundDurationMax = data.getInt("woundDurationMax", 10) * 20;
    private final double turnDistance = data.getDouble("turnDistance", 4);
    private final int turnWindow = data.getInt("turnWindow", 10);
    private final Set<LivingEntity> struck = new LinkedHashSet<>();
    private final Deque<LivingEntity> opening = new ArrayDeque<>();
    private final OpenCut openCut = DisciplineTrait.find(caster, OpenCut.class);
    private final ShadowReturn shadowReturn = DisciplineTrait.find(caster, ShadowReturn.class);
    private Vector way;
    private Location start;
    private Vector last;
    /** Blocks that are still to go. */
    private double left;
    private int stopping;
    private int opened;
    private int turnUntil;
    private boolean dashing;
    private boolean turned;
    private boolean again;
    private boolean free;
    private DashLine line;

    public BladeDash(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        // It ends itself. This is only the longest time it could take.
        keepAliveTicks = 2 * (int) Math.ceil((distance + turnDistance) / speed) + 2 * LONGEST_STOP + turnWindow + 30;
    }

    @Override
    public boolean isActing() {
        return dashing;
    }

    @Override
    public int energyNeeded() {
        CutthroatBasicAttack hunter = CutthroatBasicAttack.of(caster);
        return hunter != null && hunter.isDashFree() ? 0 : super.energyNeeded();
    }

    @Override
    protected boolean onPrecast() {
        CutthroatBasicAttack hunter = CutthroatBasicAttack.of(caster);
        free = hunter != null && hunter.isDashFree();
        if (free) energyCost = 0;
        return super.onPrecast();
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        if (free) CutthroatBasicAttack.of(caster).useFreeDash();
        halt(caster);
        begin(walkDirection(), distance);
        SkillModel.ring(look, start.clone().add(0, 1, 0), way, THEME, 0.4f, free ? 3f : 2f, 8);
        SkillSound.play(caster, "cutthroat/dash", 1f, free ? 1.2f : 1f);
        return true;
    }

    /** Ends a dash that still runs, so that another skill can take over the body. Its Wounds open at once. */
    static void halt(LivingEntity caster) {
        for (SpellbookSpell spell : caster.getActiveSpells().toArray(SpellbookSpell[]::new)) {
            if (!(spell instanceof BladeDash dash) || !dash.dashing) continue;
            dash.again = false;
            dash.stop();
            dash.turnUntil = 0;
        }
    }

    static boolean isDashing(LivingEntity caster) {
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            if (spell instanceof BladeDash dash && dash.dashing) return true;
        }
        return false;
    }

    @Override
    public boolean isDodge() {
        return true;
    }

    /** A kill paid for it, so a series of kills cannot be stopped in between. */
    @Override
    public boolean isEarned() {
        return free;
    }

    @Override
    public boolean recast() {
        if (way == null || turned || !dashing && currentTicks > turnUntil) return keepPress();
        Vector next = walkDirection();
        if (Math.toDegrees(next.angle(way)) < TURN_DEGREES) return keepPress();
        if (dashing) stop();
        while (!opening.isEmpty()) openNext();
        turned = true;
        struck.clear();
        opened = 0;
        begin(next, turnDistance);
        caster.swingMainHand();
        SkillModel.ring(look, start.clone().add(0, 1, 0), way, THEME, 0.3f, 1.8f, 7);
        SkillSound.play(caster, "cutthroat/dash", 1f, 1.25f);
        return true;
    }

    /** The same way again is a new dash, right after this one. */
    private boolean keepPress() {
        if (!dashing) return false;
        again = true;
        return true;
    }

    @Override
    public Recast recastState() {
        if (way == null || turned) return Recast.OVER;
        return dashing || currentTicks <= turnUntil ? Recast.READY : Recast.OVER;
    }

    private void begin(Vector way, double length) {
        this.way = way;
        start = caster.getLocation();
        last = start.toVector();
        left = length;
        stopping = 0;
        dashing = true;
        highSteps(true);
        line = new DashLine(look, caster.getWorld(), last.clone().add(LINE), way, THEME, "bloodline", free ? 2f : 1.4f);
        caster.swingMainHand();
        push(speed * BURST);
    }

    private void push(double pace) {
        pace = Math.min(pace, left);
        left -= pace;
        dash(way, pace);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (!dashing) {
            if (!opening.isEmpty()) openNext();
            else if (currentTicks > turnUntil) endSpell();
            return;
        }
        Vector now = caster.getLocation().toVector();
        double moved = now.distance(last);
        line.draw(now.clone().add(LINE));
        strikeAlong(now);
        last = now;
        if (left > 0.05) {
            push(speed);
        } else if (stopping++ == 0) {
            // The body glides out instead of standing still.
            dash(way, caster.isOnGround() ? 0.5 : 0.25);
        } else if (moved < 0.35 || stopping > LONGEST_STOP) {
            stop();
        }
    }

    private void strikeAlong(Vector now) {
        for (LivingEntity enemy : swept(last, now.clone().add(way.clone().multiply(0.8)), width)) {
            passThrough(enemy);
            if (struck.contains(enemy) || !hit(enemy, 1, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL)) continue;
            struck.add(enemy);
            BossControl.apply(caster, enemy, 15);
            impact(enemy, way, Impact.LIGHT);
            Location at = middle(enemy);
            SkillModel.cut(look, at, way, THEME, "crescent", 2.6f, struck.size() % 2 == 0 ? 0.7f : -0.7f, 6);
            SkillModel.scatter(look, at, way, THEME, "shard", 4, 1.5, 0.4, 0.4f, 7);
            SkillSound.play(at, "cutthroat/hit", 0.8f, 1.15f);
        }
    }

    private void stop() {
        dashing = false;
        fadeLine();
        highSteps(false);
        turnUntil = currentTicks + turnWindow;
        Combo.note(caster, BladeDash.class);
        if (shadowReturn == null) {
            caster.addEnergy(Math.min(maximumEnergyReturn, (int) (struck.size() * energyPerTarget)));
        } else {
            shadowReturn.dashed(start);
        }
        if (openCut == null) opening.addAll(struck);
        else openCut.dashed(start.clone().add(0, 0.5, 0), caster.getLocation().add(0, 0.5, 0));
        triggerTraits(struck);
        if (again) data.queue(caster);
        again = false;
    }

    private void fadeLine() {
        if (line != null) line.fade(8);
        line = null;
    }

    @Override
    protected void cleanup() {
        fadeLine();
        super.cleanup();
    }

    private void openNext() {
        LivingEntity enemy = opening.poll();
        if (enemy == null || !enemy.isValid() || enemy.isDead() || enemy.getWorld() != caster.getWorld()) return;
        opened++;
        wound(enemy, (int) Spellbook.getGrowingValue(data, caster, enemy, Attribute.ADVANTAGE_MAGICAL,
                woundDurationMin, woundDurationMax, "woundDuration"), 1);
        FlatSign.flare(look, middle(enemy), THEME, "flare", 1.3f, 4);
        SkillModel.scatter(look, middle(enemy), way.clone().multiply(-1), THEME, "shard", 7, 1.8, 0.7, 0.5f, 8);
        SkillSound.play(enemy, "cutthroat/deep", 0.7f, 1 + 0.12f * Math.min(5, opened));
        // The enemy is behind the caster by now, so they have to hear it.
        SkillSound.playTo(caster, "cutthroat/ready", 0.6f, 0.9f + 0.12f * Math.min(5, opened));
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(Spellbook.getGrowingValue(data, caster, null, Attribute.ADVANTAGE_MAGICAL,
                woundDurationMin, woundDurationMax, "woundDuration") / 20, VALUE_COLOR));
        placeholderNames.add("woundDuration");
    }
}
