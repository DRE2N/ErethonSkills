package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import org.bukkit.entity.ItemDisplay;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.warrior.HeldBlade;
import de.erethon.spellbook.spells.warrior.swordstorm.SwordstormBaseSpell;
import de.erethon.spellbook.traits.DisciplineTrait;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/**
 * Charging Slash leaves the sword behind where it began. A moment later it follows its user and cuts everyone on the way to
 * wherever they are by then. The run itself is weaker.
 */
public class EchoingSlash extends DisciplineTrait {

    private static final int FLIGHT_TICKS = 3;

    private HeldBlade image;
    private ItemDisplay ring;

    public EchoingSlash(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public double firstHit() {
        return data.getDouble("firstHit", 0.7);
    }

    /** The image of the sword stays where the run begins. */
    public void leave(Location origin, ItemStack weapon) {
        if (image != null) image.remove();
        Location at = origin.clone().add(0, 1.9, 0);
        at.setRotation(0, 0);
        image = new HeldBlade(look, at, weapon, SwordstormBaseSpell.THEME, "shard", 1.3, new Vector(0, -1, 0), 0);
        // A ring turns and closes around it until it leaves.
        if (ring != null) ring.remove();
        int delay = Math.max(1, data.getInt("delay", 14));
        Quaternionf level = SkillVfx.projectileRotation(new Vector(0, 1, 0));
        ring = keep(SkillModel.spawn(look, origin.clone().add(0, 0.9, 0), SwordstormBaseSpell.THEME, "ring_0", new Vector3f(2.6f), level), delay + 1);
        ItemDisplay closing = ring;
        later(1, () -> SkillModel.pose(closing, new Vector3f(), new Vector3f(0.6f), new Quaternionf(level).rotateX(3), delay));
        keep(image.display(), data.getInt("delay", 14) + 20);
        show(Telegraph.circle(origin, 0.8).aura().charge(data.getInt("delay", 14)));
    }

    /** @param strike hits everyone on a line with that share of the damage */
    public void echo(Location origin, Strike strike) {
        double range = data.getDouble("echoRange", 9);
        later(Math.max(1, data.getInt("delay", 14)), () -> {
            HeldBlade sword = image;
            image = null;
            if (caster.getWorld() != origin.getWorld()) {
                if (sword != null) sword.remove();
                return;
            }
            Vector way = caster.getLocation().toVector().subtract(origin.toVector());
            double reach = Math.min(range, Math.max(1.5, way.clone().setY(0).length() + 0.8));
            if (way.setY(0).lengthSquared() < 0.01) way = caster.getLocation().getDirection().setY(0.001);
            Vector direction = way.normalize();
            if (sword != null) {
                sword.pose(new Vector(0, -0.9, 0).add(direction.clone().multiply(reach - 1)), 1.3, direction, 0, FLIGHT_TICKS);
                sword.removeAfter(FLIGHT_TICKS + 2);
            }
            SkillSound.play(origin, "swordstorm/slash", 1f, 0.8f);
            SkillModel.flash(look, origin.clone().add(0, 1, 0), origin.toVector().add(new Vector(0, 1, 0)).add(direction.clone().multiply(reach)),
                    SwordstormBaseSpell.THEME, "beam_glow", 1.2f, 7);
            strike.hit(origin, direction, reach, data.getDouble("echoHit", 0.7));
        });
    }

    public interface Strike {
        void hit(Location from, Vector direction, double range, double factor);
    }
}
