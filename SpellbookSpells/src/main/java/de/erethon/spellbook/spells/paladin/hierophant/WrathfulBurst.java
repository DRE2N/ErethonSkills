package de.erethon.spellbook.spells.paladin.hierophant;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.SkillField;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Fire breaks out around the caster and throws enemies back. Kindled it hits harder and leaves a burning ring. */
@Controls(Control.KNOCKBACK)
public class WrathfulBurst extends HierophantBaseSpell {

    private static final int FLAMES = 14;

    private final double radius = data.getDouble("radius", 4.5);
    private final int delay = Math.max(2, data.getInt("delayTicks", 6));
    private final double push = data.getDouble("push", 0.7);
    private final double kindledDamage = data.getDouble("kindledDamage", 1.35);
    private final int ringTicks = data.getInt("ringTicks", 80);
    private final double ringDamage = data.getDouble("ringDamage", 0.2);
    private final double ringWidth = data.getDouble("ringWidth", 1.6);
    private final List<ItemDisplay> flames = new ArrayList<>();
    private SkillField fire;
    private Location center;
    private Telegraph ground;

    public WrathfulBurst(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = delay + 1;
    }

    @Override
    protected int castTicks() {
        return delay;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        useKindled();
        if (kindled) keepAliveTicks = delay + ringTicks;
        telegraphCircle(caster.getLocation(), radius).volume(TelegraphVolume.WAVE).charge(delay).follow(caster).show();
        SkillModel.ring(look, caster.getLocation().add(0, 1, 0), new Vector(0, 1, 0), THEME, (float) radius * 1.6f, 0.6f, delay);
        SkillSound.play(caster, "hierophant/gather", 1f, kindled ? 0.85f : 1f);
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (currentTicks == delay) burst();
        if (center == null || !kindled || currentTicks <= delay) return;
        float left = Math.min(1, (keepAliveTicks - currentTicks) / 10f);
        for (int i = 0; i < flames.size(); i++) {
            float flicker = 1 + 0.2f * (float) Math.sin(currentTicks * 0.8 + i * 2.1);
            SkillModel.pose(flames.get(i), new Vector3f(), new Vector3f(2f * flicker * left, 1.8f * left, 1.8f * left),
                    up().rotateX(currentTicks * 0.05f + i), 1);
        }
        if ((currentTicks - delay) % 10 != 0) return;
        for (LivingEntity enemy : enemies(center, radius + ringWidth / 2, 2.5)) {
            double distance = enemy.getLocation().toVector().subtract(center.toVector()).setY(0).length();
            // Only the ring burns. Its middle is a safe place, also for enemies.
            if (distance < radius - ringWidth) continue;
            if (lightHit(enemy, ringDamage)) burn(enemy);
        }
    }

    private void burst() {
        if (!caster.isValid() || caster.isDead()) return;
        center = level(caster.getLocation());
        Location middle = center.clone().add(0, 0.9, 0);
        SkillModel.pop(look, middle, THEME, "shell", 0.6f, (float) radius * 2, 8);
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 0.8f, (float) radius * (kindled ? 2.9f : 2.3f), 10);
        SkillModel.scatter(look, center.clone().add(0, 0.4, 0), new Vector(0, 1, 0), THEME, "flame", kindled ? 18 : 10, 3, 1.3, 1.6f, 11);
        SkillSound.play(center, kindled ? "hierophant/burst_kindled" : "hierophant/burst", 1.3f, 1f);
        Set<LivingEntity> struck = new HashSet<>();
        for (LivingEntity enemy : enemies(center, radius, 3)) {
            if (!lightHit(enemy, kindled ? kindledDamage : 1)) continue;
            struck.add(enemy);
            Vector out = enemy.getLocation().toVector().subtract(center.toVector()).setY(0);
            if (out.lengthSquared() < 0.01) out = facing();
            out.normalize();
            showHit(enemy, out, 1.1f);
            if (kindled) burn(enemy);
            if (!BossControl.apply(caster, enemy, kindled ? 25 : 15)) {
                Spellbook.push(caster, enemy, out.multiply(enemy instanceof Player ? push * 0.7 : push).setY(0.32));
            }
        }
        if (!struck.isEmpty()) triggerTraits(struck);
        if (!kindled) return;
        ground = telegraphCircle(center, radius + ringWidth / 2).inner(radius - ringWidth).lasting(ringTicks).show();
        for (int i = 0; i < FLAMES; i++) {
            double angle = Math.PI * 2 * i / FLAMES;
            Location at = level(center.clone().add(Math.cos(angle) * radius, 0.5, Math.sin(angle) * radius)).add(0, 0.8, 0);
            flames.add(trackVfx(SkillModel.spawn(look.shared(), at, THEME, "flame", new Vector3f(0.2f), up())));
        }
        fire = lightsShots(flames);
    }

    @Override
    protected void cleanup() {
        if (fire != null) fire.close();
        if (ground != null) ground.close();
        super.cleanup();
    }
}
