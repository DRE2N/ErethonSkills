package de.erethon.spellbook.spells.assassin.cutthroat;

import de.erethon.spellbook.combat.SkillField;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.assassin.cutthroat.DrawingBlades;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;

/** Three quick turns that move with the caster. They tear Wounds open, and those splash onto enemies without any. */
public class WhirlingBlades extends CutthroatBaseSpell {

    private static final int TURNS = 3;

    private final DrawingBlades drawing = DisciplineTrait.find(caster, DrawingBlades.class);
    private final double radius = drawing == null ? data.getDouble("radius", 3.5) : drawing.radius();
    private final int charge = drawing == null ? data.getInt("charge", 3) : drawing.charge();
    private final int hitInterval = Math.max(3, data.getInt("hitInterval", 5));
    private final double bonusDamageMultiplier = data.getDouble("bonusDamageMultiplier", 1.8);
    private final double playerWoundMultiplier = data.getDouble("playerWoundMultiplier", 1.25);
    private final double spreadRadius = data.getDouble("bleedingSpreadRadius", 3);
    private final int minimumWound = data.getInt("bleedingMinDuration", 5) * 20;
    private final int maximumWound = data.getInt("bleedingMaxDuration", 10) * 20;
    private final Set<LivingEntity> struck = new HashSet<>();
    private final Set<LivingEntity> torn = new HashSet<>();
    private final Set<LivingEntity> splashed = new HashSet<>();
    private int spreadLeft = data.getInt("maxWoundSpread", 3);
    private int turn;
    private Telegraph area;
    private ItemDisplay sweep;

    public WhirlingBlades(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = charge + hitInterval * TURNS + 3;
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
        area = telegraphCircle(caster.getLocation(), radius).charge(charge).follow(caster).show();
        if (charge > 5) SkillSound.play(caster, "cutthroat/windup", 0.9f, 0.8f);
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (turn < TURNS && currentTicks >= charge + turn * hitInterval) turn();
        if (sweep != null && sweep.isValid()) SkillVfx.move(sweep, waist());
    }

    /** Below the eyes, so that the caster looks over the blades. */
    private Location waist() {
        return caster.getLocation().add(0, caster.getHeight() * 0.38, 0);
    }

    private void turn() {
        if (turn == 0) {
            area.close();
            area = telegraphCircle(caster.getLocation(), radius).volume(TelegraphVolume.BLADES).follow(caster)
                    .strike(hitInterval * TURNS).show();
        }
        turn++;
        show();
        SkillField light = SkillField.around(SkillField.Kind.LIGHT, caster, caster.getLocation());
        if (light != null) light.combine(caster, caster);
        for (LivingEntity enemy : enemies(caster.getLocation(), radius, 2.5)) {
            if (!caster.hasLineOfSight(enemy)) continue;
            // Wounds that this whirl made itself are not torn open again.
            boolean wounded = !splashed.contains(enemy) && !torn.contains(enemy) && wounds(enemy) > 0;
            boolean strong = wounded || torn.contains(enemy);
            double factor = !strong ? 1 : enemy instanceof Player ? playerWoundMultiplier : bonusDamageMultiplier;
            // The turns share the damage of the skill.
            if (!hit(enemy, factor / TURNS, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL)) continue;
            Vector out = enemy.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
            showHit(enemy, out.lengthSquared() < 0.01 ? new Vector(0, 1, 0) : out.rotateAroundY(-Math.PI / 2), strong ? 1.2f : 0.7f);
            if (struck.add(enemy)) BossControl.apply(caster, enemy, 10);
            if (wounded) {
                torn.add(enemy);
                closeWounds(enemy);
                if (drawing == null) splash(enemy);
            }
            if (drawing != null) drawing.draw(enemy);
        }
        if (turn == TURNS) triggerTraits(struck);
    }

    private void splash(LivingEntity source) {
        SkillModel.pop(look, middle(source), THEME, "shell", 0.4f, 2f, 7);
        int ticks = (int) Spellbook.getGrowingValue(data, caster, null, Attribute.ADVANTAGE_MAGICAL, minimumWound, maximumWound, "bleedingDuration");
        for (LivingEntity enemy : enemies(source.getLocation(), spreadRadius, 2.5)) {
            if (spreadLeft <= 0) return;
            if (enemy == source || torn.contains(enemy) || wounds(enemy) > 0) continue;
            spreadLeft--;
            splashed.add(enemy);
            SkillModel.flash(look, middle(source), middle(enemy).toVector(), THEME, "beam", 0.3f, 8);
            wound(enemy, ticks, 1);
        }
    }

    private void show() {
        if (sweep != null) sweep.remove();
        float size = (float) radius * 2.1f;
        float start = (float) Math.toRadians(-caster.getLocation().getYaw()) + turn * 2.1f;
        Quaternionf tilt = new Quaternionf().rotateZ(turn % 2 == 0 ? 0.12f : -0.12f);
        ItemDisplay display = trackVfx(SkillModel.spawn(look, waist(), THEME, "sweep", new Vector3f(size * 0.8f),
                new Quaternionf(tilt).rotateY(start)));
        sweep = display;
        var plugin = Spellbook.getInstance().getImplementer();
        var scheduler = plugin.getServer().getScheduler();
        // Two parts, because a display takes the shorter way around if it is told to turn by more than half a circle.
        trackVfxTask(scheduler.runTaskLater(plugin, () -> SkillModel.pose(display, new Vector3f(),
                new Vector3f(size, size * 0.8f, size), new Quaternionf(tilt).rotateY(start - 2.6f), 2), 1));
        trackVfxTask(scheduler.runTaskLater(plugin, () -> SkillModel.pose(display, new Vector3f(),
                new Vector3f(size * 1.05f, 0.01f, size * 1.05f), new Quaternionf(tilt).rotateY(start - 5.2f), 3), 3));
        caster.swingMainHand();
        SkillSound.play(caster, "cutthroat/whirl", 0.9f, 0.9f + 0.12f * turn);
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
