package de.erethon.spellbook.spells.assassin.shadow;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.Facing;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookFeedback;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.Vector;

/**
 * Slips through an enemy to the other side and stabs. Whoever turns in time takes a weak hit; from behind it hits hard
 * and gives the energy for a Shadow Jump back. A dagger mark is used up for more damage.
 */
public class Backstab extends ShadowBaseSpell implements MovementSkill {

    private final int reach = data.getInt("range", 9);
    private final int strikeDelay = Math.max(1, data.getInt("strikeDelay", 5));
    private final double rearDegrees = data.getDouble("rearDegrees", 70);
    private final double rearMultiplier = data.getDouble("rearMultiplier", 1.7);
    private final double markMultiplier = data.getDouble("markMultiplier", 1.4);
    private final int rearEnergy = data.getInt("rearEnergy", 15);
    private final double echoDamageMultiplier = data.getDouble("echoDamageMultiplier", 0.4);

    private Location landing;
    private Telegraph warning;

    public Backstab(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = strikeDelay + 1;
    }

    @Override
    protected int castTicks() {
        return strikeDelay;
    }

    @Override
    protected boolean onPrecast() {
        target = aimed(reach, 14);
        if (target == null) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET);
            return false;
        }
        landing = landing();
        if (landing == null) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET);
            return false;
        }
        return super.onPrecast();
    }

    /** Behind the enemy as the caster sees them, else beside them, else in front of them. */
    private Location landing() {
        Vector way = target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        if (way.lengthSquared() < 0.01) way = caster.getLocation().getDirection().setY(0);
        if (way.lengthSquared() < 0.01) way = new Vector(0, 0, 1);
        way.normalize().multiply(target.getWidth() / 2 + 1.1);
        for (int turn : new int[]{0, 40, -40, 80, -80, 130, -130, 180}) {
            Location at = target.getLocation().add(way.clone().rotateAroundY(Math.toRadians(turn)));
            at = floor(at);
            if (!fits(at) || Math.abs(at.getY() - target.getLocation().getY()) > 1.5) at.setY(target.getLocation().getY());
            if (!fits(at)) continue;
            Vector look = target.getBoundingBox().getCenter().subtract(at.toVector().add(new Vector(0, caster.getEyeHeight(), 0)));
            return at.setDirection(look);
        }
        return null;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        Location start = caster.getLocation();
        LivingEcho.smoke(look, start, 1.5f);
        SkillModel.flash(look, start.clone().add(0, 1, 0), landing.toVector().add(new Vector(0, 1, 0)), THEME, "beam", 0.8f, 8);
        caster.teleport(landing, PlayerTeleportEvent.TeleportCause.PLUGIN);
        caster.setFallDistance(0);
        LivingEcho.smoke(look, landing, 1.2f);
        SkillSound.play(landing, "shadow/jump", 1f, 0.8f);
        warning = telegraphCircle(target.getLocation(), target.getWidth() / 2 + 0.6).charge(strikeDelay).follow(target).show();
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (currentTicks == strikeDelay) stab();
    }

    private void stab() {
        caster.swingMainHand();
        if (!target.isValid() || target.isDead() || target.getWorld() != caster.getWorld()
                || target.getLocation().distance(caster.getLocation()) > 3.6 + target.getWidth() / 2) return;
        boolean marked = target.getTags().contains(ShadowMark.tag(caster));
        // Bosses are too large to be run around.
        boolean rear = Facing.isExposed(caster, target, rearDegrees) || BossControl.apply(caster, target, 0);
        double factor = (rear ? rearMultiplier : 1) * (marked ? markMultiplier : 1);
        boolean confirmed = hit(target, factor, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL);
        Location at = target.getLocation().add(0, target.getHeight() * 0.6, 0);
        Vector direction = at.toVector().subtract(caster.getEyeLocation().toVector());
        thrust(at, direction, rear);
        LivingEcho echo = LivingEcho.of(caster);
        if (echo != null && echo.location().distance(target.getLocation()) <= 12) {
            // The echo appears on the other side and stabs along.
            Location other = target.getLocation().add(target.getLocation().toVector().subtract(caster.getLocation().toVector())
                    .setY(0).add(new Vector(0.001, 0, 0)).normalize().multiply(target.getWidth() / 2 + 1.1));
            echo.moveTo(floor(other));
            echo.swing(target);
            hit(target, factor * echoDamageMultiplier, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL);
            thrust(at, direction.clone().multiply(-1), false);
        }
        if (!confirmed) return;
        if (marked) ShadowMark.consume(caster, target);
        if (rear) caster.addEnergy(rearEnergy);
        BossControl.apply(caster, target, rear && marked ? 50 : 20);
        SkillSound.play(at, rear ? "shadow/backstab" : "shadow/hit", 1.1f, 1f);
        if (marked) SkillModel.pop(look, at, THEME, "shell", 0.4f, 3f, 7);
    }

    private void thrust(Location at, Vector direction, boolean strong) {
        if (direction.lengthSquared() < 0.01) return;
        Vector way = direction.clone().normalize();
        SkillModel.thrust(look, at, way, THEME, "dagger", strong ? 2.4f : 1.6f, 5);
        SkillModel.ring(look, at, way, THEME, 0.2f, strong ? 3f : 1.6f, 8);
        SkillModel.scatter(look, at, way, THEME, "shard", strong ? 14 : 5, strong ? 2.6 : 1.4, 0.5, 0.6f, 9);
    }

    @Override
    protected void cleanup() {
        if (warning != null) warning.close();
        super.cleanup();
    }
}
