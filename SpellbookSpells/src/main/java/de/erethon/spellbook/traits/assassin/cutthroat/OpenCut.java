package de.erethon.spellbook.traits.assassin.cutthroat;

import org.bukkit.entity.ItemDisplay;
import de.erethon.spellbook.spells.assassin.cutthroat.CutthroatBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/** Blade Dash leaves a cut in the air. It bursts when you dash or dodge back through it. The dash itself causes no wound. */
public class OpenCut extends DisciplineTrait {

    private Location from;
    private Location to;
    private int openedAt;
    private Telegraph cut;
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
        from = null;
        Vector way = end.toVector().subtract(start.toVector()).setY(0);
        if (way.length() < 1) return;
        from = start.clone();
        to = end.clone();
        openedAt = now();
        cut = show(Telegraph.lane(start, way, way.length(), width() * 0.5).lasting(data.getInt("duration", 80)).timer());
        gash = keep(SkillModel.beam(look, start.clone().add(0, 1.1, 0), end.toVector().add(new Vector(0, 1.1, 0)), CutthroatBaseSpell.THEME, "beam_glow", 0.45f),
                data.getInt("duration", 80));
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
                || now() - openedAt > data.getInt("duration", 80) || now() - openedAt < 8) return false;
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
        show(Telegraph.lane(start, way, way.length(), width()).volume(TelegraphVolume.SLASH).strike(12));
        if (gash != null) gash.remove();
        SkillModel.flash(look, start.clone().add(0, 1.1, 0), end.toVector().add(new Vector(0, 1.1, 0)), CutthroatBaseSpell.THEME, "beam", 1.2f, 9);
        for (double share = 0.2; share < 1; share += 0.3) {
            Location at = start.clone().add(way.clone().multiply(share)).add(0, 1.1, 0);
            SkillModel.cut(look, at, way, CutthroatBaseSpell.THEME, "crescent", 3f, share < 0.4 ? 0.8f : -0.8f, 7);
            SkillModel.scatter(look, at, null, CutthroatBaseSpell.THEME, "shard", 5, 1.8, 1, 0.45f, 9);
        }
        SkillSound.play(middle, "cutthroat/execute", 0.8f, 1.2f);
        for (LivingEntity enemy : enemies(middle, way.length() / 2 + 2)) {
            if (distanceToLine(enemy.getLocation(), start, end) > width() / 2 + 0.4) continue;
            if (hurt(enemy, power("damage", 0.8, Attribute.ADVANTAGE_PHYSICAL), PDamageType.PHYSICAL)) {
                effect(enemy, "Bleeding", data.getInt("woundTicks", 120), 2);
                BossControl.apply(caster, enemy, 20);
            }
        }
    }
}
