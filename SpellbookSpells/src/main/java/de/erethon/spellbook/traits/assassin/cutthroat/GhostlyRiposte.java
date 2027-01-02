package de.erethon.spellbook.traits.assassin.cutthroat;

import de.erethon.spellbook.spells.assassin.cutthroat.CutthroatBaseSpell;
import de.erethon.spellbook.spells.vfx.FlatSign;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Projectile;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

/** A dodged hit marks its attacker. The next Precise Stab reaches them from afar and strikes from behind. Dodges are much shorter. */
public class GhostlyRiposte extends DisciplineTrait {

    private LivingEntity marked;
    private int until;
    private Telegraph sign;

    public GhostlyRiposte(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @Override
    public void onEvade(Entity attacker) {
        LivingEntity source = attacker instanceof LivingEntity living ? living
                : attacker instanceof Projectile projectile && projectile.getShooter() instanceof LivingEntity shooter ? shooter : null;
        if (source == null || !Spellbook.canAttack(caster, source)) return;
        int window = data.getInt("window", 60);
        if (sign != null) sign.close();
        marked = source;
        // The key only works with enough energy, even if the stab then costs none.
        caster.setEnergy(Math.max(caster.getEnergy(), Math.min(caster.getMaxEnergy(), data.getInt("stabEnergy", 25))));
        until = now() + window;
        sign = sign(source, 1.1, window);
        int end = until;
        FlatSign.carry(look, source, CutthroatBaseSpell.THEME, "reticle", 0.9f, 1, window, () -> usable() && marked == source && until == end).across();
        SkillSound.playTo(caster, "cutthroat/ready", 0.9f, 1.2f);
    }

    public int range() {
        return data.getInt("range", 8);
    }

    public boolean isMarked(@Nullable LivingEntity target) {
        return target != null && target == marked && until > now() && target.isValid() && target.getWorld() == caster.getWorld();
    }

    /** Puts the caster behind the marked enemy, or at least next to them if there is no room. */
    public void strikeFromBehind() {
        LivingEntity target = marked;
        marked = null;
        if (sign != null) sign.close();
        Vector back = target.getLocation().getDirection().setY(0);
        if (back.lengthSquared() < 0.0001) back = new Vector(0, 0, 1);
        Location behind = target.getLocation().subtract(back.normalize().multiply(1.4));
        if (!isFree(behind)) {
            Vector way = caster.getLocation().toVector().subtract(target.getLocation().toVector()).setY(0);
            if (way.lengthSquared() < 0.01) return;
            behind = target.getLocation().add(way.normalize().multiply(1.4));
            if (!isFree(behind)) return;
        }
        behind.setDirection(target.getEyeLocation().toVector().subtract(behind.clone().add(0, caster.getEyeHeight(), 0).toVector()));
        SkillModel.pop(look, chest(caster), CutthroatBaseSpell.THEME, "shell", 1.8f, 0.1f, 6);
        SkillModel.flash(look, chest(caster), behind.toVector().add(new Vector(0, 1.1, 0)), CutthroatBaseSpell.THEME, "beam_twist", 0.5f, 9);
        caster.teleport(behind);
        caster.setFallDistance(0);
        SkillModel.scatter(look, behind.clone().add(0, 1.1, 0), null, CutthroatBaseSpell.THEME, "shard", 7, 1.4, 1, 0.4f, 8);
        SkillSound.play(behind, "cutthroat/leap", 0.8f, 1.35f);
    }

    private static boolean isFree(Location place) {
        return place.getBlock().isPassable() && place.clone().add(0, 1, 0).getBlock().isPassable()
                && !place.getBlock().isLiquid()
                && (!place.clone().subtract(0, 1, 0).getBlock().isPassable() || !place.clone().subtract(0, 2, 0).getBlock().isPassable());
    }
}
