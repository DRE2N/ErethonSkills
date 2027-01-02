package de.erethon.spellbook.spells.assassin.shadow;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.utils.Facing;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookFeedback;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Appears at the back of an enemy and stabs after a moment that they hear coming. Whoever turns in time takes a weak hit, from behind it hits hard. A
 * dagger mark is used up for more damage. A kill gives the energy for the next step back, and the next blow is unseen.
 */
public class Backstab extends ShadowBaseSpell implements MovementSkill {

    private final int reach = data.getInt("range", 9);
    private final int strikeDelay = Math.max(1, data.getInt("strikeDelay", 7));
    private final double rearDegrees = data.getDouble("rearDegrees", 70);
    private final double rearMultiplier = data.getDouble("rearMultiplier", 1.7);
    private final double markMultiplier = data.getDouble("markMultiplier", 1.4);
    private final int rearEnergy = data.getInt("rearEnergy", 15);
    private final double echoDamageMultiplier = data.getDouble("echoDamageMultiplier", 0.4);
    private final int killEnergy = data.getInt("killEnergy", 30);
    private final int unseenTicks = data.getInt("unseenTicks", 60);

    /** As fast as somebody sprints, so that walking away is no answer but a dodge is. */
    private static final double FOLLOW = 0.3, FOLLOW_FROM = 1.9;

    private Location landing;
    private Telegraph warning;
    /** Two arcs of shadow that close around the enemy until the blow. */
    private final List<ItemDisplay> grasp = new ArrayList<>();

    public Backstab(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = strikeDelay + 5;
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

    /** At the back of the enemy, else beside them, else in front of them. */
    private Location landing() {
        Vector way = target.getLocation().getDirection().setY(0).multiply(-1);
        if (way.lengthSquared() < 0.01) way = target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        if (way.lengthSquared() < 0.01) way = new Vector(0, 0, 1);
        way.normalize().multiply(target.getWidth() / 2 + 1.1);
        for (int turn : new int[]{0, 40, -40, 80, -80, 130, -130, 180}) {
            Location at = target.getLocation().add(way.clone().rotateAroundY(Math.toRadians(turn)));
            at = floor(at);
            if (!fits(at) || Math.abs(at.getY() - target.getLocation().getY()) > 1.5) at.setY(target.getLocation().getY());
            if (!fits(at) || !reaches(at, target)) continue;
            Vector look = target.getBoundingBox().getCenter().subtract(at.toVector().add(new Vector(0, caster.getEyeHeight(), 0)));
            return at.setDirection(look);
        }
        return null;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        Location start = caster.getLocation();
        LivingEcho.smoke(look, start, 1.3f);
        SkillModel.flash(look, start.clone().add(0, 1, 0), landing.toVector().add(new Vector(0, 1, 0)), THEME, "beam", 0.8f, 8);
        caster.teleport(landing, PlayerTeleportEvent.TeleportCause.PLUGIN);
        caster.setFallDistance(0);
        SkillModel.ring(look, landing.clone().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, 2f, 0.4f, 6);
        // It comes from the back, so they know where to turn.
        SkillSound.play(landing, "shadow/jump", 1.6f, 0.8f);
        SkillSound.playTo(target, "shadow/ready", 1.6f, 0.5f);
        warning = telegraphCircle(target.getLocation(), target.getWidth() / 2 + 0.6).charge(strikeDelay).follow(target).show();
        close();
        return true;
    }

    /** They stand left and right of the enemy as the caster sees it. */
    private void close() {
        Vector side = target.getLocation().toVector().subtract(landing.toVector()).setY(0).rotateAroundY(Math.PI / 2);
        if (side.lengthSquared() < 0.01) return;
        side.normalize();
        float size = (float) Math.clamp(target.getHeight() * 1.15, 1.6, 4);
        for (int way : new int[]{1, -1}) {
            Vector out = side.clone().multiply(way);
            Quaternionf turn = SkillVfx.projectileRotation(out).rotateX((float) Math.PI / 2);
            ItemDisplay arc = trackVfx(SkillModel.spawn(look, middle(target), THEME, "slash", new Vector3f(size * 1.25f), turn));
            SkillModel.pose(arc, out.clone().multiply(size * 0.45).toVector3f(), new Vector3f(size * 1.25f), turn, 0);
            trackVfxTask(Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(),
                    () -> SkillModel.pose(arc, new Vector3f(), new Vector3f(size * 0.85f), turn, strikeDelay), 1));
            grasp.add(arc);
        }
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (currentTicks < strikeDelay && target.isValid() && target.getWorld() == caster.getWorld()) grasp.forEach(arc -> SkillVfx.move(arc, middle(target)));
        if (currentTicks < strikeDelay && isRunning()) rush(target, 1.3, FOLLOW);
        if (currentTicks == strikeDelay) stab();
    }

    private boolean isRunning() {
        return target.isValid() && !target.isDead() && target.getWorld() == caster.getWorld() && !caster.isSneaking()
                && target.getLocation().distance(caster.getLocation()) - target.getWidth() / 2 > FOLLOW_FROM;
    }

    private void stab() {
        grasp.forEach(ItemDisplay::remove);
        grasp.clear();
        caster.swingMainHand();
        if (!target.isValid() || target.isDead() || target.getWorld() != caster.getWorld()
                || target.getLocation().distance(caster.getLocation()) > 3.6 + target.getWidth() / 2) {
            missed();
            return;
        }
        boolean marked = target.getTags().contains(ShadowMark.tag(caster));
        // Bosses are too large to be run around.
        boolean rear = Facing.isExposed(caster, target, rearDegrees) || Unseen.isFrom(caster, target) || BossControl.apply(caster, target, 0);
        double factor = (rear ? rearMultiplier : 1) * (marked ? markMultiplier : 1) * opening(target);
        boolean confirmed = hit(target, factor, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL);
        if (confirmed) {
            Unseen.spend(caster);
            finisher(target);
        }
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
            needle(look, at, direction.clone().multiply(-1), 2.6, 0.3f, 6);
            SkillModel.ring(look, at, direction.clone().multiply(-1), THEME, 0.2f, 1.6f, 8);
        }
        if (!confirmed) return;
        impact(target, direction, rear ? marked ? Impact.HUGE : Impact.HEAVY : Impact.MEDIUM);
        if (marked) ShadowMark.consume(caster, target);
        if (target.isDead()) vanishAfterKill();
        if (rear) caster.addEnergy(rearEnergy);
        BossControl.apply(caster, target, rear && marked ? 50 : 20);
        SkillSound.play(at, rear ? "shadow/backstab" : "shadow/hit", 1.1f, 1f);
        if (marked) SkillModel.pop(look, at, THEME, "shell", 0.4f, 3f, 7);
    }

    private void vanishAfterKill() {
        caster.addEnergy(killEnergy);
        Unseen.grant(caster, null, unseenTicks);
        SkillModel.scatter(look, middle(caster), new Vector(0, 1, 0), THEME, "shard", 8, 1.6, 1, 0.5f, 10);
        SkillSound.playTo(caster, "shadow/ready", 1f, 0.9f);
    }

    private void thrust(Location at, Vector direction, boolean strong) {
        if (direction.lengthSquared() < 0.01) return;
        Vector way = direction.clone().normalize();
        stab(look, caster, at, way, strong ? 1.5 : 1.1);
        if (strong) needle(look, at, way, 5, 0.42f, 7);
        SkillModel.ring(look, at, way, THEME, 0.2f, strong ? 3f : 1.6f, 8);
        SkillModel.scatter(look, at, way, THEME, "shard", strong ? 14 : 5, strong ? 2.6 : 1.4, 0.5, 0.6f, 9);
    }

    @Override
    protected void cleanup() {
        if (warning != null) warning.close();
        super.cleanup();
    }
}
