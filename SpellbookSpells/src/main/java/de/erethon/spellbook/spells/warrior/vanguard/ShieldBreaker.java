package de.erethon.spellbook.spells.warrior.vanguard;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * An overhead blow on the ground ahead. Whoever hides behind a block, Stability or Resistance loses it and is stunned,
 * everyone else is slowed.
 */
@Controls({Control.SLOW, Control.STUN})
public class ShieldBreaker extends VanguardBaseSpell {

    private final double range = data.getDouble("range", 4.5);
    private final double halfWidth = data.getDouble("halfWidth", 1);
    private final int windupTicks = Math.max(3, data.getInt("windupTicks", 9));
    private final int stunTicks = data.getInt("stunTicks", 40);
    private final int playerStunTicks = data.getInt("playerStunTicks", 16);
    private final int shieldDownTicks = data.getInt("shieldDownTicks", 100);
    private final int slowDuration = data.getInt("slowDuration", 4) * 20;
    private final int slowStacks = data.getInt("slowStacks", 2);
    private final EffectData stability = Spellbook.getEffectData("Stability");
    private final EffectData resistance = Spellbook.getEffectData("Resistance");
    private final EffectData stun = Spellbook.getEffectData("Stun");
    private final EffectData slow = Spellbook.getEffectData("Slow");
    private Vector way;
    private Telegraph warning;

    public ShieldBreaker(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = windupTicks + 1;
    }

    @Override
    protected int castTicks() {
        return windupTicks;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        way = facing();
        warning = telegraphLane(caster.getLocation(), way, range, halfWidth * 2).charge(windupTicks).show();
        SkillSound.play(caster, "vanguard/lift", 0.8f, 1.25f);
        if (caster.isOnGround()) caster.setVelocity(way.clone().multiply(0.1).setY(0.24));
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (way != null && currentTicks == windupTicks) strike();
    }

    private void strike() {
        if (!caster.isValid() || caster.isDead()) return;
        Location from = caster.getLocation();
        Location front = from.clone().add(way.clone().multiply(range * 0.55));
        caster.swingMainHand();
        SkillModel.cut(look, front.clone().add(0, 1.2, 0), way, THEME, "sweep", 4.6f, 90, 7);
        SkillModel.thrust(look, front.clone().add(0, 1.6, 0), new Vector(0, -1, 0).add(way.clone().multiply(0.5)), THEME, "axe", 2.8f, 6);
        breakGround(front, 6, 1);
        SkillSound.play(front, "vanguard/slam", 1f, 1.15f);
        for (LivingEntity enemy : enemies(from.clone().add(way.clone().multiply(range / 2)), range / 2 + 1, 2.5)) {
            Vector offset = enemy.getLocation().toVector().subtract(from.toVector()).setY(0);
            double forward = offset.dot(way);
            double side = offset.clone().subtract(way.clone().multiply(forward)).length();
            double reach = enemy.getWidth() / 2;
            if (forward < -reach || forward > range + reach || side > halfWidth + reach) continue;
            boolean opened = open(enemy);
            if (!axeHit(enemy, 1) && !opened) continue;
            boolean boss = BossControl.apply(caster, enemy, opened ? 50 : 25);
            showHit(enemy, way, opened ? 1.7f : 1.1f);
            if (!opened) {
                enemy.addEffect(caster, slow, slowDuration, slowStacks);
                SkillSound.play(enemy, "vanguard/hit", 1f, 0.95f);
                continue;
            }
            if (!boss) enemy.addEffect(caster, stun, enemy instanceof Player ? playerStunTicks : stunTicks, 1);
            SkillModel.scatter(look, middle(enemy), way, THEME, "shield", 3, 2.2, 1, 0.8f, 12);
            SkillModel.ring(look, middle(enemy), way, THEME, 0.4f, 3.6f, 9);
            SkillSound.play(enemy, "vanguard/shatter", 1.2f, 1f);
        }
    }

    /** @return whether there was a guard to break */
    private boolean open(LivingEntity enemy) {
        boolean opened = false;
        for (EffectData guard : new EffectData[]{stability, resistance}) {
            if (guard == null || !enemy.hasEffect(guard)) continue;
            enemy.removeEffect(guard);
            opened = true;
        }
        if (enemy instanceof Player player && player.isBlocking()) {
            lowerGuard(player, shieldDownTicks);
            opened = true;
        }
        return opened;
    }

    @Override
    protected void cleanup() {
        if (warning != null) warning.close();
        super.cleanup();
    }
}
