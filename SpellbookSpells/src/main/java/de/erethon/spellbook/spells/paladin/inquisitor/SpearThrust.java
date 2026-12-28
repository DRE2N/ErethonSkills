package de.erethon.spellbook.spells.paladin.inquisitor;

import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.Comparator;
import java.util.List;

/** A long thrust through everyone in line. Whoever is hit by the tip gets twice the Judgement and more damage. */
public class SpearThrust extends InquisitorBaseSpell {

    private final double range = data.getDouble("range", 5);
    private final double tipLength = data.getDouble("tipLength", 1.7);
    private final double tipDamage = data.getDouble("tipDamage", 1.35);
    private final double width = data.getDouble("width", 1.2);
    private final int maxTargets = data.getInt("maxTargets", 3);

    public SpearThrust(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        Location from = caster.getEyeLocation().add(0, -0.3, 0);
        LivingEntity enemy = caster instanceof Player ? null : aimed(range + 1, 60);
        Vector way = enemy == null ? from.getDirection() : middle(enemy).subtract(from).toVector().normalize();
        caster.swingMainHand();
        SkillModel.thrust(look, from.clone().add(way.clone().multiply(range * 0.55)), way, THEME, "spear", (float) range * 0.8f, 6);
        SkillModel.flash(look, from.clone().add(way), from.toVector().add(way.clone().multiply(range)), THEME, "beam_glow", 0.8f, 7);
        SkillSound.play(caster, "inquisitor/thrust", 1f, 1f);
        // The body goes into the thrust, but never over an edge by itself.
        if (caster.isOnGround() && !caster.isSneaking()) {
            caster.setVelocity(caster.getVelocity().add(way.clone().setY(0).multiply(0.28)));
        }

        List<LivingEntity> line = enemies(from.clone().add(way.clone().multiply(range / 2)), range / 2 + 1.5, range / 2 + 2).stream()
                .filter(target -> target.getBoundingBox().expand(width / 2).rayTrace(from.toVector(), way, range) != null
                        || target.getBoundingBox().contains(from.toVector()))
                .sorted(Comparator.comparingDouble(target -> middle(target).distanceSquared(from)))
                .limit(maxTargets).toList();
        boolean tipped = false;
        for (LivingEntity target : line) {
            boolean tip = middle(target).distance(from) - target.getWidth() / 2 >= range - tipLength;
            if (!spearHit(target, tip ? tipDamage : 1)) continue;
            judge(target, tip ? 2 : 1);
            BossControl.apply(caster, target, tip ? 35 : 25);
            showHit(target, way, tip ? 1.6f : 1);
            if (tip && !tipped) {
                tipped = true;
                SkillModel.ring(look, middle(target), way, THEME, 0.3f, 2.8f, 8);
            }
        }
        if (!line.isEmpty()) SkillSound.play(line.getFirst(), tipped ? "inquisitor/tip" : "inquisitor/hit", 1f, 1f);
        return true;
    }
}
