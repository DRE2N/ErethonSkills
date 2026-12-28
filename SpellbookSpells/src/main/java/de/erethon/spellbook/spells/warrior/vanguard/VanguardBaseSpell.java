package de.erethon.spellbook.spells.warrior.vanguard;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.warrior.WarriorBaseSpell;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

public class VanguardBaseSpell extends WarriorBaseSpell {

    public static final String THEME = "vanguard";

    public VanguardBaseSpell(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
    }

    @Override
    public boolean onCast() {
        boolean cast = super.onCast();
        if (cast) {
            caster.addEnergy(data.getInt("energyBuildUpFromUse", 0));
        }
        return cast;
    }

    /** The level direction of the blow. Mobs strike at whoever they fight. */
    protected Vector facing() {
        LivingEntity enemy = caster instanceof Player ? null : aimed(24, 90);
        Vector way = enemy == null ? caster.getLocation().getDirection() : enemy.getLocation().toVector().subtract(caster.getLocation().toVector());
        way.setY(0);
        return way.lengthSquared() < 1.0E-4 ? new Vector(0, 0, 1) : way.normalize();
    }

    protected boolean axeHit(LivingEntity target, double factor) {
        return hit(target, factor, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL);
    }

    /** Knocks a raised guard down. A shield cannot be raised again for the given time. */
    public static void lowerGuard(Player player, int shieldDownTicks) {
        if (player.getActiveItem().getType() == Material.SHIELD) {
            player.setCooldown(Material.SHIELD, shieldDownTicks);
        }
        player.clearActiveItem();
    }

    protected void showHit(LivingEntity target, Vector way, float size) {
        SkillModel.cut(look, middle(target), way, THEME, "flare", size * 1.6f, 0, 6);
        SkillModel.scatter(look, middle(target), way, THEME, "shard", 6, 1.5 * size, 0.7, 0.45f * size, 8);
    }

    /** Broken ground that is thrown up. */
    protected void breakGround(Location at, int pieces, float size) {
        for (int i = 0; i < 3; i++) {
            SkillModel.scatter(look, at.clone().add(0, 0.15, 0), new Vector(0, 1, 0), THEME, "rock_" + i, Math.max(1, pieces / 3), 1.6 * size, 0.8, 0.5f * size, 10);
        }
    }
}
