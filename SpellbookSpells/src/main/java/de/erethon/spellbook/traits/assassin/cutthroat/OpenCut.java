package de.erethon.spellbook.traits.assassin.cutthroat;

import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.assassin.cutthroat.CutthroatBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Blade Dash leaves a cut in the air. It bursts when you dash or dodge back through it. The dash itself causes no wound. */
public class OpenCut extends DisciplineTrait {

    private Location from;
    private Location to;
    private int openedAt;
    private Telegraph cut;
    private static final int PULSE_TICKS = 8;
    /** Leans to the side, so that it is also seen from above. */
    private static final float LEAN = 0.45f;
    /** Hangs in the air until it bursts. */
    private ItemDisplay gash;

    public OpenCut(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public void dashed(Location start, Location end) {
        if (crosses(start, end)) {
            burst();
            return;
        }
        if (cut != null) cut.close();
        if (gash != null) gash.remove();
        gash = null;
        from = null;
        Vector way = end.toVector().subtract(start.toVector()).setY(0);
        if (way.length() < 1) return;
        from = start.clone();
        to = end.clone();
        openedAt = now();
        cut = show(Telegraph.lane(start, way, way.length(), width() * 0.5).lasting(data.getInt("duration", 80)).timer());
        int duration = data.getInt("duration", 80);
        ItemDisplay open = keep(SkillModel.spawn(look, start.clone().add(way.clone().multiply(0.5)).add(0, 0.6, 0), CutthroatBaseSpell.THEME, "gash",
                new Vector3f((float) way.length(), 0.05f, 1), lying(way)), duration);
        gash = open;
        float length = (float) way.length();
        boolean[] wide = {false};
        repeat(1, PULSE_TICKS, duration / PULSE_TICKS, () -> {
            wide[0] = !wide[0];
            if (gash == open) SkillModel.pose(open, new Vector3f(), new Vector3f(length, wide[0] ? 1.15f : 0.85f, 1), lying(way), PULSE_TICKS);
        });
    }

    private static Quaternionf lying(Vector way) {
        return SkillVfx.projectileRotation(way).rotateX(LEAN);
    }

    /** It is torn wide open, then it is gone. */
    private void tear(Vector way) {
        if (gash == null) return;
        ItemDisplay torn = gash;
        gash = null;
        float length = (float) way.length();
        SkillModel.pose(torn, new Vector3f(), new Vector3f(length * 1.05f, 2.6f, 1), lying(way), 2);
        later(3, () -> SkillModel.pose(torn, new Vector3f(), new Vector3f(length * 1.1f, 0.02f, 1), lying(way), 5));
        later(9, torn::remove);
    }

    @Override
    public void onDodge(Vector direction) {
        Location start = caster.getLocation();
        if (crosses(start, start.clone().add(direction.clone().multiply(3)))) burst();
    }

    /** The dash itself opens and crosses cuts when it ends. */
    @Override
    public void onDodgeSkill(Vector direction) {
    }

    private double width() {
        return data.getDouble("width", 2);
    }

    private boolean crosses(Location start, Location end) {
        if (from == null || from.getWorld() != start.getWorld() || Math.abs(from.getY() - start.getY()) > 3
                || now() - openedAt > data.getInt("duration", 80) || now() - openedAt < 5) return false;
        for (int step = 0; step <= 8; step++) {
            Location place = start.clone().add(end.toVector().subtract(start.toVector()).multiply(step / 8.0));
            if (distanceToLine(place, from, to) <= 1) return true;
        }
        return false;
    }

    private void burst() {
        Location start = from;
        Location end = to;
        from = null;
        if (cut != null) cut.close();
        Vector way = end.toVector().subtract(start.toVector()).setY(0);
        Location middle = start.clone().add(way.clone().multiply(0.5));
        show(Telegraph.lane(start, way, way.length(), width()).strike(12));
        tear(way);
        Vector across = way.clone().rotateAroundY(Math.PI / 2);
        int side = 1;
        for (double share = 0.2; share < 1; share += 0.3) {
            Location at = start.clone().add(way.clone().multiply(share)).add(0, 0.6, 0);
            side = -side;
            SkillModel.cut(look, at, across.clone().multiply(side), CutthroatBaseSpell.THEME, "slash", 2.2f, 0.9f, 7);
            SkillModel.scatter(look, at, null, CutthroatBaseSpell.THEME, "shard", 5, 1.8, 1, 0.45f, 9);
        }
        SkillSound.play(middle, "cutthroat/execute", 0.8f, 1.2f);
        for (LivingEntity enemy : enemies(middle, way.length() / 2 + 2)) {
            if (distanceToLine(enemy.getLocation(), start, end) > width() / 2 + 0.4) continue;
            if (hurt(enemy, power("damage", 0.8, Attribute.ADVANTAGE_PHYSICAL), PDamageType.PHYSICAL)) {
                effect(enemy, "Bleeding", data.getInt("woundTicks", 120), 2);
                BossControl.apply(caster, enemy, 20);
                Impact.MEDIUM.land(caster, enemy, way, null);
            }
        }
    }
}
