package de.erethon.spellbook.effects.warrior;

import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.scheduler.BukkitTask;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;

/**
 * Razor Mark Effect - Applied by Bladeweaver abilities.
 * Stacks up to 5 times. Can be consumed by certain abilities for bonus effects.
 * Each stack represents a vulnerability created by the Bladeweaver's spectral blades.
 */
public class RazorMarkEffect extends SpellEffect {

    private final SkillLook look = SkillLook.of(caster, getClass());

    private static final Color RAZOR_MARK_COLOR = Color.fromRGB(255, 165, 40);
    private static final String BLADE = "sig_warrior_bladeweaver_bladedash_lead_f4";
    private static final float BLADE_SIZE = 0.95f;

    private final List<ItemDisplay> blades = new ArrayList<>();
    private BukkitTask display;

    public RazorMarkEffect(EffectData data, LivingEntity caster, LivingEntity target, int duration, int stacks) {
        super(data, caster, target, duration, stacks);
    }

    @Override
    public void onApply() {
        Location loc = target.getLocation().add(0, 1.5, 0);
        Particle.DustOptions dust = new Particle.DustOptions(RAZOR_MARK_COLOR, 1.2f);
        target.getWorld().spawnParticle(Particle.DUST, loc, 8, 0.3, 0.3, 0.3, 0, dust);
        target.getWorld().playSound(loc, Sound.BLOCK_CHAIN_HIT, 0.5f, 1.8f);
        if (display == null) {
            // A task of its own, so that the blades also go when the creature disappears without losing the effect.
            display = Bukkit.getScheduler().runTaskTimer(Spellbook.getInstance().getImplementer(), this::showBlades, 0, 2);
        }
    }

    @Override
    public void onRemove() {
        hideBlades();
        playExpireEffect();
    }

    /** One blade per stack, fanned out above the head and pointing at the creature. */
    private void showBlades() {
        if (!target.isValid() || target.isDead()) {
            hideBlades();
            return;
        }
        Location above = target.getLocation().add(0, target.getHeight() + 1.0, 0);
        int stacks = getStacks();
        if (blades.size() != stacks) {
            blades.forEach(ItemDisplay::remove);
            blades.clear();
            for (int i = 0; i < stacks; i++) {
                float fan = (i - (stacks - 1) / 2f) * 26f;
                blades.add(SkillVfx.plane(look, above, BLADE, BLADE_SIZE, Display.Billboard.CENTER,
                        new Quaternionf().rotateZ((float) Math.toRadians(-90 + fan)).mul(SkillVfx.artRotation(BLADE))));
            }
        }
        for (ItemDisplay blade : blades) SkillVfx.move(blade, above);
    }

    private void hideBlades() {
        if (display != null) display.cancel();
        display = null;
        blades.forEach(ItemDisplay::remove);
        blades.clear();
    }

    private void playExpireEffect() {
        Location loc = target.getLocation().add(0, 1.5, 0);
        Particle.DustOptions dust = new Particle.DustOptions(RAZOR_MARK_COLOR, 0.6f);
        target.getWorld().spawnParticle(Particle.DUST, loc, 5, 0.2, 0.2, 0.2, 0, dust);
    }
}

