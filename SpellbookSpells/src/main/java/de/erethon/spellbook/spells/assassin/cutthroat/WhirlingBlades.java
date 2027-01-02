package de.erethon.spellbook.spells.assassin.cutthroat;

import org.bukkit.inventory.ItemStack;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.spells.warrior.HeldBlade;
import de.erethon.spellbook.combat.SkillField;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.assassin.cutthroat.DrawingBlades;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Three turns, each faster and wider than the one before. They go wherever the caster goes, also through a dash. The last one
 * throws back whoever has no Wound, and tears the Wounds of the others open: what they would still bleed comes at once.
 */
public class WhirlingBlades extends CutthroatBaseSpell {

    private static final int TURNS = 3;
    private static final double[] REACH = {0.75, 0.9, 1.1};
    /** What part of the damage each turn deals. */
    private static final double[] SHARE = {0.25, 0.25, 0.5};
    private static final double STEP = 0.45;
    private static final int DRAW_INTERVAL = 6;
    /** Each turn is a short jerk, then the blades stand still and go out. So all three can be told apart. */
    private static final int JERK_TICKS = 2;
    private static final int FADE_TICKS = 3;
    /** A display takes the shorter way around if it is told to turn by half a circle or more. */
    private static final float HALF_TURN = 2.9f;
    /** Every turn begins a bit further around. */
    private static final float TURN_OFFSET = 1.1f;
    /** Where the bright edge of the first cut is. The second one is on the other side. */
    private static final double CUT_HEAD = -0.7;
    /** How large the weapon is for each block of reach. */
    private static final double BLADE_SHARE = 0.5;

    private final DrawingBlades drawing = DisciplineTrait.find(caster, DrawingBlades.class);
    private final double radius = drawing == null ? data.getDouble("radius", 3.5) : drawing.radius();
    private final int charge = drawing == null ? data.getInt("charge", 3) : drawing.charge();
    private final int hitInterval = Math.max(3, data.getInt("hitInterval", 5));
    private final double bleedingShare = data.getDouble("bleedingShare", 1);
    private final double playerBleedingShare = data.getDouble("playerBleedingShare", 1);
    private final double spreadRadius = data.getDouble("bleedingSpreadRadius", 3);
    private final int minimumWound = data.getInt("bleedingMinDuration", 5) * 20;
    private final int maximumWound = data.getInt("bleedingMaxDuration", 10) * 20;
    private final Set<LivingEntity> struck = new HashSet<>();
    private int spreadLeft = data.getInt("maxWoundSpread", 3);
    private int turn;
    private int nextTurn = charge;
    private Telegraph area;
    private final List<ItemDisplay> arcs = new ArrayList<>();
    /** The weapon at the front of both cuts. Empty if the caster holds none. */
    private final List<HeldBlade> blades = new ArrayList<>();
    private int turnedAt;

    public WhirlingBlades(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = charge + hitInterval * TURNS + 4;
    }

    @Override
    public boolean isActing() {
        return turn < TURNS;
    }

    @Override
    protected int castTicks() {
        return charge;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        area = telegraphCircle(caster.getLocation(), radius * REACH[TURNS - 1]).charge(charge).follow(caster).show();
        caster.swingMainHand();
        SkillSound.play(caster, "cutthroat/windup", charge > 5 ? 0.9f : 0.4f, charge > 5 ? 0.8f : 1.5f);
        SkillModel.ring(look, waist(), new Vector(0, 1, 0), THEME, (float) radius * 1.4f, 1, Math.max(4, charge));
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (turn < TURNS && currentTicks >= nextTurn) turn();
        else if (turn == 0 && drawing != null && currentTicks % DRAW_INTERVAL == 1) {
            // From the rim to the hips, like the enemies.
            float start = currentTicks * 0.9f;
            ItemDisplay pull = arc((float) radius * 2, start);
            pose(pull, 1, 1.2f, start - 2.4f, DRAW_INTERVAL - 1);
            removeArc(pull, DRAW_INTERVAL);
            for (LivingEntity enemy : enemies(caster.getLocation(), radius, 2.5)) {
                if (caster.hasLineOfSight(enemy)) drawing.draw(enemy);
            }
        }
        for (ItemDisplay arc : arcs) SkillVfx.move(arc, waist());
        for (HeldBlade blade : blades) blade.move(waist());
        int age = currentTicks - turnedAt;
        if (turn > 0 && age > 0 && age <= JERK_TICKS) swing(age / (float) JERK_TICKS, 1);
    }

    /** Below the eyes, so that the caster looks over the blades. */
    private Location waist() {
        return caster.getLocation().add(0, caster.getHeight() * 0.38, 0);
    }

    private void turn() {
        if (turn == 0) {
            area.close();
            area = telegraphCircle(caster.getLocation(), radius).follow(caster)
                    .strike(hitInterval * TURNS).show();
        }
        double reach = radius * REACH[turn];
        double share = SHARE[turn];
        turn++;
        boolean last = turn == TURNS;
        // 7, 5 and 3 ticks as it is configured usually.
        int length = Math.max(2, hitInterval + 4 - 2 * turn);
        nextTurn = currentTicks + length;
        area.radius(reach);
        show(reach);
        // The blades pull the caster along, but never against a dash.
        if (caster.isOnGround() && !walkInput().isZero() && !BladeDash.isDashing(caster)) dash(walkInput(), STEP);
        SkillField light = SkillField.around(SkillField.Kind.LIGHT, caster, caster.getLocation());
        if (light != null) light.combine(caster, caster);
        List<LivingEntity> torn = new ArrayList<>();
        for (LivingEntity enemy : enemies(caster.getLocation(), reach, 2.5)) {
            if (!caster.hasLineOfSight(enemy)) continue;
            int wounds = last ? wounds(enemy) : 0;
            boolean rip = wounds > 0;
            double damage = share * Spellbook.getVariedAttributeBasedDamage(data, caster, enemy, true, Attribute.ADVANTAGE_PHYSICAL);
            if (rip) damage += woundDamage(enemy, wounds) * (enemy instanceof Player ? playerBleedingShare : bleedingShare);
            if (!deal(enemy, damage, PDamageType.PHYSICAL)) continue;
            Vector out = enemy.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
            if (out.lengthSquared() < 0.01) out = forward();
            boolean thrown = last && !rip && drawing == null;
            showHit(enemy, thrown ? out : out.clone().rotateAroundY(-Math.PI / 2), rip ? 1.5f : last ? 1.1f : 0.7f,
                    thrown ? Impact.HEAVY : last ? Impact.MEDIUM : Impact.LIGHT);
            if (struck.add(enemy)) BossControl.apply(caster, enemy, 10);
            if (rip) {
                closeWounds(enemy);
                torn.add(enemy);
                SkillModel.scatter(look, middle(enemy), out, THEME, "shard", 8, 2, 0.8, 0.5f, 9);
                SkillSound.play(enemy, "cutthroat/deep", 0.9f, 1f);
            }
            if (drawing != null) drawing.draw(enemy);
        }
        if (!last) return;
        if (drawing == null) torn.forEach(enemy -> splash(enemy, torn));
        triggerTraits(struck);
    }

    private void splash(LivingEntity source, List<LivingEntity> torn) {
        SkillModel.pop(look, middle(source), THEME, "shell", 0.4f, 2f, 7);
        int ticks = (int) Spellbook.getGrowingValue(data, caster, null, Attribute.ADVANTAGE_MAGICAL, minimumWound, maximumWound, "bleedingDuration");
        for (LivingEntity enemy : enemies(source.getLocation(), spreadRadius, 2.5)) {
            if (spreadLeft <= 0) return;
            if (enemy == source || torn.contains(enemy) || wounds(enemy) > 0) continue;
            spreadLeft--;
            SkillModel.flash(look, middle(source), middle(enemy).toVector(), THEME, "beam", 0.3f, 8);
            wound(enemy, ticks, 1);
        }
    }

    private ItemDisplay arc(float size, float angle) {
        ItemDisplay arc = trackVfx(SkillModel.spawn(look, waist(), THEME, "swipe_0", new Vector3f(size, 1, size), new Quaternionf().rotateY(angle)));
        arcs.add(arc);
        return arc;
    }

    private void pose(ItemDisplay arc, int delay, float size, float angle, int ticks) {
        trackVfxTask(Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), () ->
                SkillModel.pose(arc, new Vector3f(), new Vector3f(size, 1, size), new Quaternionf().rotateY(angle), ticks), delay));
    }

    private void removeArc(ItemDisplay arc, int delay) {
        trackVfxTask(Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), () -> {
            arcs.remove(arc);
            arc.remove();
        }, delay));
    }

    /** @param part how much of the half turn is done */
    private void swing(float part, int ticks) {
        double reach = radius * REACH[turn - 1];
        Quaternionf turned = new Quaternionf().rotateY(turn * TURN_OFFSET - HALF_TURN * part);
        for (int i = 0; i < blades.size(); i++) blades.get(i).ride(turned, CUT_HEAD + Math.PI * i, reach * 0.45, reach * BLADE_SHARE, ticks);
    }

    private void drawBlades() {
        ItemStack weapon = HeldWeapon.of(caster);
        if (weapon == null) return;
        for (int i = 0; i < 2; i++) {
            HeldBlade blade = new HeldBlade(look, waist(), weapon, THEME, "shard", 0.01, forward(), 0);
            trackVfx(blade.display());
            blades.add(blade);
        }
    }

    /** Two blades, half a turn each, so that together they reach everybody around. */
    private void show(double reach) {
        float size = (float) reach * 2;
        float start = turn * TURN_OFFSET;
        if (turn == 1) drawBlades();
        turnedAt = currentTicks;
        swing(0, 0);
        ItemDisplay arc = arc(size * 0.85f, start);
        pose(arc, 1, size, start - HALF_TURN, JERK_TICKS);
        trackVfxTask(Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(),
                () -> arc.setItemStack(SkillModel.item(THEME, "swipe_1")), 2 + JERK_TICKS));
        removeArc(arc, 2 + JERK_TICKS + FADE_TICKS);
        // The last one is the hard one.
        if (turn == TURNS) SkillModel.ring(look, waist(), new Vector(0, 1, 0), THEME, size * 0.5f, size * 1.15f, 6);
        caster.swingMainHand();
        SkillSound.play(caster, "cutthroat/whirl", turn == TURNS ? 1.1f : 0.8f, 0.8f + 0.17f * turn);
    }

    @Override
    protected void cleanup() {
        if (area != null) area.close();
        super.cleanup();
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(Spellbook.getGrowingValue(data, caster, null, Attribute.ADVANTAGE_MAGICAL,
                minimumWound, maximumWound, "bleedingDuration") / 20, VALUE_COLOR));
        placeholderNames.add("bleedingDuration");
    }
}
