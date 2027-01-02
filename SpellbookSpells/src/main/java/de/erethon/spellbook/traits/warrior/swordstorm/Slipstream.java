package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.joml.Vector3f;
import org.bukkit.entity.ItemDisplay;
import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.spells.warrior.swordstorm.SwordstormBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * A Charging Slash out of a sprint leaves a lane of wind. Allies who step into it are carried along once, run faster and get Stability. It
 * loses the extra damage of the sprint.
 */
@AllySupport
public class Slipstream extends DisciplineTrait {

    private static final double GUST_LENGTH = 2.6;

    public Slipstream(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public void open(Location origin, Vector direction) {
        double length = data.getDouble("length", 10);
        double width = data.getDouble("width", 2.5);
        Location end = origin.clone().add(direction.clone().multiply(length));
        Location middle = origin.clone().add(direction.clone().multiply(length / 2));
        SkillSound.play(origin, "swordstorm/wave", 1f, 0.8f);
        Vector side = new Vector(-direction.getZ(), 0, direction.getX());
        int[] gust = {0};
        Set<UUID> carried = new HashSet<>();
        repeat(1, 4, data.getInt("duration", 80) / 4, () -> {
            Location at = origin.clone().add(direction.clone().multiply((gust[0]++ * 1.7) % length)).add(0, 0.9, 0);
            SkillModel.ring(look, at, direction, SwordstormBaseSpell.THEME, (float) width * 0.5f, (float) width, 9);
            // Long streaks run along both sides, so that everybody sees where it blows.
            for (int edge = -1; edge <= 1; edge += 2) {
                double start = ((gust[0] + (edge > 0 ? 2 : 0)) * 2.9) % Math.max(0.1, length - GUST_LENGTH * 2);
                blow(origin.clone().add(direction.clone().multiply(start)).add(side.clone().multiply(edge * width * 0.38)).add(0, 0.5, 0), direction);
            }
        });
        zone(Telegraph.lane(origin, direction, length, width).aura().color(Color.fromRGB(0xFF8A3C)), middle, length / 2 + 1,
                entity -> isAlly(entity) && distanceToLine(entity.getLocation(), origin, end) <= width / 2 + 0.3,
                data.getInt("duration", 80), 10,
                ally -> {
                    effect(ally, "Speed", data.getInt("speedTicks", 50), 1);
                    if (!carried.add(ally.getUniqueId())) return;
                    effect(ally, "Stability", data.getInt("stabilityTicks", 60), data.getInt("stabilityStacks", 1));
                    carry(ally, direction);
                });
    }

    private void blow(Location from, Vector direction) {
        Vector end = from.toVector().add(direction.clone().multiply(GUST_LENGTH));
        ItemDisplay wind = keep(SkillModel.beam(look, from, end, SwordstormBaseSpell.THEME, "streak", 0.4f), 11);
        later(1, () -> SkillModel.pose(wind, direction.clone().multiply(GUST_LENGTH).toVector3f(), new Vector3f((float) GUST_LENGTH, 0.01f, 0.01f),
                SkillVfx.projectileRotation(direction), 9));
    }

    /** Only those who walk along with the wind, or it would throw people back. */
    private void carry(LivingEntity ally, Vector direction) {
        if (ally instanceof Player player && (player.isSneaking() || player.getLocation().getDirection().setY(0).dot(direction) < 0.3)) return;
        ally.setVelocity(direction.clone().multiply(data.getDouble("gust", 1.1)).setY(0.25));
        SkillModel.ring(look, chest(ally), direction, SwordstormBaseSpell.THEME, 0.5f, 2.4f, 7);
        SkillSound.play(ally, "swordstorm/rush", 0.7f, 1.3f);
    }
}
