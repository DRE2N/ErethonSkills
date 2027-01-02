package de.erethon.spellbook.traits.assassin.cutthroat;

import de.erethon.spellbook.spells.vfx.LooseProp;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.assassin.cutthroat.BladeDash;
import de.erethon.spellbook.combat.Combo;
import de.erethon.spellbook.combat.Impact;
import de.erethon.papyrus.PDamageType;
import org.bukkit.attribute.Attribute;
import de.erethon.spellbook.spells.assassin.cutthroat.CutthroatBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.util.Vector;

/**
 * Sneaking shortly after a Blade Dash takes you back to where it began and wounds everyone on the way. It counts as the end
 * of a dash, so a Precise Stab right after it is a lunge. The dash returns no energy.
 */
public class ShadowReturn extends DisciplineTrait implements Listener {

    private Location start;
    private int until;
    private Telegraph sign;
    /** The weapon of the caster, stuck where the dash began. */
    private SkillProp blade;

    public ShadowReturn(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public void dashed(Location from) {
        int window = data.getInt("window", 30);
        if (sign != null) sign.close();
        start = from.clone();
        until = now() + window;
        sign = show(Telegraph.circle(from, 0.9).aura().lasting(window).timer());
        endBlade();
        blade = LooseProp.show(look, "return_blade", from, 1, window, prop -> usable());
        blade.wield("blade", HeldWeapon.of(caster), 1);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent event) {
        if (event.getPlayer() != caster || !event.isSneaking() || start == null || until <= now()
                || start.getWorld() != caster.getWorld() || caster.isInsideVehicle()) return;
        Location back = start;
        start = null;
        if (sign != null) sign.close();
        back.setYaw(caster.getYaw());
        back.setPitch(caster.getPitch());
        endBlade();
        SkillModel.pop(look, chest(caster), CutthroatBaseSpell.THEME, "shell", 1.8f, 0.1f, 6);
        SkillModel.flash(look, chest(caster), back.toVector().add(new Vector(0, 1.1, 0)), CutthroatBaseSpell.THEME, "beam_twist", 0.5f, 9);
        Location from = caster.getLocation();
        caster.teleport(back);
        Combo.note(caster, BladeDash.class);
        cut(from, back);
        caster.setVelocity(new Vector());
        caster.setFallDistance(0);
        SkillModel.ring(look, back.clone().add(0, 1.1, 0), back.getDirection(), CutthroatBaseSpell.THEME, 0.4f, 3f, 8);
        SkillModel.scatter(look, back.clone().add(0, 1.1, 0), null, CutthroatBaseSpell.THEME, "shard", 8, 1.6, 1, 0.45f, 9);
        SkillSound.play(back, "cutthroat/leap", 0.8f, 1.25f);
    }

    private void endBlade() {
        if (blade != null) blade.end();
        blade = null;
    }

    private void cut(Location from, Location back) {
        Vector way = back.toVector().subtract(from.toVector());
        Location middle = from.clone().add(way.clone().multiply(0.5));
        for (LivingEntity enemy : enemies(middle, way.length() / 2 + 1.5)) {
            if (distanceToLine(enemy.getLocation(), from, back) > data.getDouble("width", 1.4) / 2 + enemy.getWidth() / 2) continue;
            if (!hurt(enemy, power("damage", 0.3, Attribute.ADVANTAGE_PHYSICAL), PDamageType.PHYSICAL)) continue;
            effect(enemy, "Bleeding", data.getInt("woundTicks", 120), 1);
            Impact.LIGHT.land(caster, enemy, way, null);
            SkillModel.scatter(look, chest(enemy), way, CutthroatBaseSpell.THEME, "shard", 6, 1.7, 0.6, 0.45f, 8);
            SkillSound.play(enemy, "cutthroat/deep", 0.7f, 1.2f);
        }
    }
}
