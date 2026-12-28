package de.erethon.spellbook.traits.assassin.cutthroat;

import org.joml.Vector3f;
import org.joml.Quaternionf;
import org.bukkit.entity.ItemDisplay;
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

/** Sneaking shortly after a Blade Dash takes you back to where it began. The dash returns no energy. */
public class ShadowReturn extends DisciplineTrait implements Listener {

    private Location start;
    private int until;
    private Telegraph sign;
    private ItemDisplay door;

    public ShadowReturn(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public void dashed(Location from) {
        int window = data.getInt("window", 30);
        if (sign != null) sign.close();
        start = from.clone();
        until = now() + window;
        sign = show(Telegraph.circle(from, 0.9).aura().lasting(window).timer());
        if (door != null) door.remove();
        door = keep(SkillModel.spawn(look, from.clone().add(0, 1.1, 0), CutthroatBaseSpell.THEME, "portal", 0.1f), window);
        ItemDisplay opened = door;
        later(1, () -> SkillModel.pose(opened, new Vector3f(), new Vector3f(1.9f), new Quaternionf(), 5));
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
        if (door != null) door.remove();
        SkillModel.pop(look, chest(caster), CutthroatBaseSpell.THEME, "shell", 1.8f, 0.1f, 6);
        SkillModel.flash(look, chest(caster), back.toVector().add(new Vector(0, 1.1, 0)), CutthroatBaseSpell.THEME, "beam_twist", 0.5f, 9);
        caster.teleport(back);
        caster.setVelocity(new Vector());
        caster.setFallDistance(0);
        SkillModel.ring(look, back.clone().add(0, 1.1, 0), back.getDirection(), CutthroatBaseSpell.THEME, 0.4f, 3f, 8);
        SkillModel.scatter(look, back.clone().add(0, 1.1, 0), null, CutthroatBaseSpell.THEME, "shard", 8, 1.6, 1, 0.45f, 9);
        SkillSound.play(back, "cutthroat/leap", 0.8f, 1.25f);
    }
}
