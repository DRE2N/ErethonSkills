package de.erethon.spellbook.spells.assassin.shadow;

import de.erethon.spellbook.combat.Combo;
import de.erethon.spellbook.combat.Impact;
import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.SpellListeners;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookFeedback;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * Sends out an echo of the caster to the aimed place, or behind the aimed enemy, where it strikes at once. It strikes along
 * with every weapon hit and copies Dagger Throw, Backstab and the seal. Pressing again swaps places with it. A swap together
 * with a hit is a cross cut: both strike through the enemy, who is off balance the first time. Enemies can destroy the echo.
 */
public class ShadowEcho extends ShadowBaseSpell implements Listener, Recastable {

    private static final int FIRST_SWAP = 5;
    private static final int SWAP_PAUSE = 10;
    private static final int FIRST_STRIKE = 4;
    private static final double CROSS_REACH = 5;
    private static final double ECHO_REACH = 3.4;

    private final double sendRange = data.getDouble("sendRange", 12);
    private final double swapRange = data.getDouble("maxReturnRange", 24);
    private final int crossWindow = data.getInt("crossWindow", 10);
    private final double crossMultiplier = data.getDouble("crossMultiplier", 2);
    private LivingEcho echo;
    private LivingEntity lastStruck;
    private int lastHit = -1000;
    private int crossUntil = -1;
    private boolean crossing;
    /** Swaps are free, so otherwise every blow would meet somebody off balance. */
    private boolean threwOff;
    private boolean striking;
    private Telegraph ring;
    private int nextSwap;
    private int nextStrike;

    public ShadowEcho(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = duration * 20;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        echo = LivingEcho.summon(caster, aimedPlace());
        adopt();
        SkillSound.play(caster, "shadow/echo", 1f, 1f);
        SkillModel.flash(look, caster.getLocation().add(0, 1, 0), echo.location().toVector().add(new Vector(0, 1, 0)), THEME, "beam_glow", 1.4f, 8);
        Silhouette.unfold(look, echo.location(), echo.location().toVector().subtract(caster.getLocation().toVector()), 4);
        nextSwap = FIRST_SWAP;
        nextStrike = FIRST_STRIKE;
        SpellListeners.register(this);
        return true;
    }

    private Location aimedPlace() {
        Location eye = caster.getEyeLocation();
        Vector direction = eye.getDirection();
        LivingEntity enemy = aimed(sendRange, 7);
        if (enemy != null) {
            Vector way = enemy.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
            way = (way.lengthSquared() < 0.01 ? forward() : way.normalize()).multiply(enemy.getWidth() / 2 + 1.2);
            for (int turn : new int[]{0, 40, -40, 80, -80}) {
                Location behind = floor(enemy.getLocation().add(way.clone().rotateAroundY(Math.toRadians(turn))));
                if (!fits(behind) || Math.abs(behind.getY() - enemy.getLocation().getY()) > 2) continue;
                behind.setDirection(way.clone().rotateAroundY(Math.toRadians(turn)).multiply(-1));
                return behind;
            }
        }
        RayTraceResult hit = eye.getWorld().rayTraceBlocks(eye, direction, sendRange, FluidCollisionMode.NEVER, true);
        double distance = hit == null ? sendRange : hit.getHitPosition().distance(eye.toVector()) - 0.7;
        // From far to near until the body fits.
        for (; distance > 0.8; distance -= 0.6) {
            Location at = floor(eye.clone().add(direction.clone().multiply(distance)).add(0, -0.5, 0));
            at.setPitch(0);
            if (fits(at)) return at;
        }
        return caster.getLocation();
    }

    private void adopt() {
        if (ring != null) ring.close();
        ring = telegraphCircle(echo.location(), 0.9).aura().follow(echo.body()).lasting(keepAliveTicks - currentTicks).timer().show();
    }

    @Override
    public boolean recast() {
        if (echo == null || LivingEcho.of(caster) != echo) return false;
        if (currentTicks < nextSwap) return true;
        Location there = echo.location();
        Location here = caster.getLocation();
        if (there.distance(here) > swapRange || !fits(there)) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET_BLOCK);
            return true;
        }
        nextSwap = currentTicks + SWAP_PAUSE;
        // The caster keeps looking where they look, so that they do not lose their aim.
        there.setYaw(here.getYaw());
        there.setPitch(here.getPitch());
        Vector speed = caster.getVelocity();
        caster.teleport(there, PlayerTeleportEvent.TeleportCause.PLUGIN);
        caster.setVelocity(speed);
        caster.setFallDistance(0);
        echo.moveTo(here);
        // Dark for a moment, but the caster never loses sight.
        LivingEcho.smoke(look, there, 1f);
        SkillModel.flash(look, here.clone().add(0, 1, 0), there.toVector().add(new Vector(0, 1, 0)), THEME, "beam_twist", 0.8f, 9);
        SkillModel.flash(look, here.clone().add(0, 1, 0), there.toVector().add(new Vector(0, 1, 0)), THEME, "beam_glow", 1.4f, 8);
        SkillSound.play(here, "shadow/swap", 0.9f, 0.95f);
        SkillSound.play(there, "shadow/swap", 1f, 1.05f);
        Combo.note(caster, ShadowEcho.class);
        if (currentTicks - lastHit <= crossWindow && crossCut(lastStruck)) return true;
        crossUntil = currentTicks + crossWindow;
        return true;
    }

    private boolean crossCut(LivingEntity enemy) {
        if (enemy == null || !enemy.isValid() || enemy.isDead() || enemy.getWorld() != caster.getWorld() || echo == null || !echo.isAlive()
                || Math.min(enemy.getLocation().distance(caster.getLocation()), enemy.getLocation().distance(echo.location())) > CROSS_REACH) return false;
        crossUntil = -1;
        lastHit = -1000;
        crossing = true;
        caster.swingMainHand();
        echo.swing(enemy);
        Vector middle = middle(enemy).toVector();
        float roll = 0.8f;
        for (Location from : new Location[]{middle(caster), echo.location().add(0, 1, 0)}) {
            Vector way = middle.clone().subtract(from.toVector());
            if (way.lengthSquared() < 0.01) continue;
            SkillModel.flash(look, from, middle.clone().add(way.normalize().multiply(1.5)), THEME, "beam", 0.5f, 7);
            stab(look, caster, middle(enemy), way, 1.4);
            SkillModel.cut(look, middle(enemy), way, THEME, "slash", 2.8f, roll, 7);
            roll = -roll;
        }
        boolean confirmed = hit(enemy, crossMultiplier, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL);
        crossing = false;
        if (!confirmed) return true;
        impact(enemy, middle.subtract(middle(caster).toVector()), Impact.MEDIUM);
        if (!threwOff) openings().throwOff(caster, enemy);
        threwOff = true;
        SkillSound.play(enemy, "shadow/backstab", 1f, 1.25f);
        return true;
    }

    @Override
    public Recast recastState() {
        return echo != null && LivingEcho.of(caster) == echo ? Recast.READY : Recast.OVER;
    }

    @Override
    protected void onTick() {
        super.onTick();
        LivingEcho current = LivingEcho.of(caster);
        if (current != echo) {
            endSpell();
            return;
        }
        if (currentTicks == FIRST_STRIKE - 1 && echo.nearestEnemy(ECHO_REACH) != null) strike();
        if (currentTicks % 5 == 0) {
            LivingEntity enemy = echo.nearestEnemy(8);
            if (enemy != null) echo.face(enemy.getBoundingBox().getCenter());
        }
        if (currentTicks % 8 == 0) {
            SkillModel.scatter(look, echo.location().add(0, 0.8, 0), new Vector(0, 1, 0), THEME, "shard", 2, 1.2, 0.7, 0.35f, 11);
        }
    }

    /** Remembers whom the caster hit last, with the weapon or a skill, for the cross cut. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAnyHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        if (crossing || striking || event.getDamager() != caster || source == null || event.getFinalDamage() <= 0
                || source.type() != CombatSource.Type.BASIC_ATTACK && source.type() != CombatSource.Type.SPELL
                || !(event.getEntity() instanceof LivingEntity enemy)) return;
        lastStruck = enemy;
        lastHit = currentTicks;
        if (currentTicks > crossUntil) return;
        crossUntil = -1;
        Bukkit.getScheduler().runTask(Spellbook.getInstance().getImplementer(), () -> {
            if (caster.isValid()) crossCut(enemy);
        });
    }

    /** The echo strikes when the weapon of the caster hits, at whoever stands next to it. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWeaponHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        if (event.getDamager() != caster || source == null || source.type() != CombatSource.Type.BASIC_ATTACK
                || event.getFinalDamage() <= 0 || currentTicks < nextStrike || echo == null || !echo.isAlive()) return;
        nextStrike = currentTicks + 6;
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), this::strike, 2);
    }

    private void strike() {
        if (echo == null || !echo.isAlive() || !caster.isValid()) return;
        LivingEntity enemy = echo.nearestEnemy(ECHO_REACH);
        echo.swing(enemy);
        if (enemy == null) return;
        Location middle = echo.eye().add(0, -0.4, 0);
        Vector way = enemy.getBoundingBox().getCenter().subtract(middle.toVector());
        SkillModel.cut(look, middle.clone().add(way.clone().multiply(0.4)), way, THEME, "crescent", 2.2f,
                nextStrike % 12 < 6 ? 0.6f : -0.6f, 5);
        striking = true;
        boolean confirmed = hit(enemy, 1, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL);
        striking = false;
        if (confirmed) {
            impact(enemy, way, Impact.LIGHT);
            SkillSound.play(enemy, "shadow/hit", 0.7f, 1.2f);
        }
    }

    @Override
    protected void cleanup() {
        SpellListeners.unregister(this);
        if (ring != null) ring.close();
        // The cloak may have left a new one.
        if (echo != null && LivingEcho.of(caster) == echo) echo.vanish();
        super.cleanup();
    }
}
