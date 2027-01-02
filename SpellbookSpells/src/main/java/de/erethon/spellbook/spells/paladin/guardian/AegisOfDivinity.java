package de.erethon.spellbook.spells.paladin.guardian;

import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.SkillField;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.Recastable;

import de.erethon.spellbook.spells.vfx.FlatSign;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.utils.SpellListeners;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A sanctuary under a dome. It heals allies, throws out whoever enters, stops projectiles and saves one ally from death.
 * Everything it stops lights a ray of the sun wheel above and charges the blast it ends with. Pressing the key again ends it
 * early.
 */
@Controls(Control.KNOCKBACK)
@AllySupport
public class AegisOfDivinity extends GuardianBaseSpell implements Listener, Recastable {

    /** The second press counts from here on, so that a double press does not waste the skill. */
    private static final int EARLIEST = 20;
    private static final int SHIELDS = 6;
    private static final int RAYS = 10;
    private static final double MODEL_SIZE = 1.7;
    /** The flat wheel of light: how high it hangs, and where its rays begin. */
    private static final double WHEEL_HEIGHT = 9;
    private static final double WHEEL_RADIUS = 1.5;
    private static final int OPEN_TICKS = 8;
    /** The shields stand in the ground until then. */
    private static final int TURNS_FROM = 26;
    /** From the moment in which shields and wheel draw back until the blow. */
    private static final int WINDUP = 9;
    private static final int FALL_TICKS = 7;
    private static final int BURST_TICKS = 20;
    private static final double PROMISE_HEIGHT = 3.2;

    private final double innerRadius = data.getDouble("innerRadius", 5);
    private final double outerRadius = data.getDouble("outerRadius", 8);
    private final double resurrectionRange = data.getDouble("resurrectionRange", 8);
    private final double healMin = data.getDouble("healMin", 25);
    private final double healMax = data.getDouble("healMax", 50);
    private final int sanctuaryDuration = data.getInt("sanctuaryDuration", 160);
    private final double chargePerStop = data.getDouble("chargePerStop", 0.12);
    private final double maximumCharge = data.getDouble("maximumCharge", 1.2);
    private final double blastPush = data.getDouble("blastPush", 0.9);
    private final Set<LivingEntity> repelled = new HashSet<>();
    private final List<SkillProp> shields = new ArrayList<>();
    private Location center;
    private final List<ItemDisplay> rays = new ArrayList<>();
    private ItemDisplay hub;
    private ItemDisplay core;
    private int lit;
    private Telegraph innerArea;
    private Telegraph outerArea;
    private boolean rescueUsed;
    /** Hangs in the middle for as long as somebody can still be saved. */
    private FlatSign promise;
    private int releasedAt = -1;
    private boolean ended;
    private double charge;
    private SkillField light;

    public AegisOfDivinity(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = sanctuaryDuration;
    }

    @Override
    protected boolean onPrecast() {
        return super.onPrecast() && hasEnergy(caster, data);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        SpellListeners.register(this);
        center = caster.getLocation();
        innerArea = telegraphCircle(center, innerRadius).aura().lasting(sanctuaryDuration).show();
        outerArea = telegraphCircle(center, outerRadius).inner(innerRadius).volume(TelegraphVolume.SANCTUM).lasting(sanctuaryDuration).timer().show();
        light = carriesLight(outerRadius, () -> center);
        hangWheel();
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 1f, (float) outerRadius * 2f, 12);
        SkillSound.play(center, "guardian/aegis", 2f, 1f);
        promise = FlatSign.at(look.shared(), center.clone().add(0, PROMISE_HEIGHT, 0), THEME, "halo", 1.1f).across();
        heal(1);
        return true;
    }

    private void hangWheel() {
        Location top = center.clone().add(0, WHEEL_HEIGHT, 0);
        hub = trackVfx(SkillModel.spawn(look, top, THEME, "ring_0", new Vector3f(0.1f), flat()));
        core = trackVfx(SkillModel.spawn(look, top, THEME, "flare", 0.1f));
        core.setBillboard(Display.Billboard.CENTER);
        for (int i = 0; i < RAYS; i++) rays.add(trackVfx(SkillModel.spawn(look, top, THEME, "shard", new Vector3f(0.1f), SkillVfx.projectileRotation(ray(i)))));
    }

    private static Quaternionf flat() {
        return SkillVfx.projectileRotation(new Vector(0, 1, 0));
    }

    private static Vector ray(int index) {
        double angle = Math.PI * 2 * index / RAYS;
        return new Vector(Math.cos(angle), 0, Math.sin(angle));
    }

    /** @param down how far it has come down, in blocks */
    private void poseWheel(double down, float size, int ticks) {
        float drop = (float) -down;
        SkillModel.pose(hub, new Vector3f(0, drop, 0), new Vector3f((float) WHEEL_RADIUS * 2.2f * size), flat(), ticks);
        // On its way down it passes the eyes of whoever stands in the middle.
        float glow = down > 0 ? 0.3f : (1.4f + 1.6f * lit / RAYS) * size;
        SkillModel.pose(core, new Vector3f(0, drop, 0), new Vector3f(glow), new Quaternionf(), ticks);
        for (int i = 0; i < RAYS; i++) {
            boolean shines = i < lit;
            float length = (shines ? 2f : 0.6f) * size;
            Vector3f at = ray(i).multiply(WHEEL_RADIUS * size + length / 2).toVector3f().add(0, drop, 0);
            SkillModel.pose(rays.get(i), at, new Vector3f(length, shines ? 1.7f : 0.6f, shines ? 1.7f : 0.6f), SkillVfx.projectileRotation(ray(i)), ticks);
        }
    }

    private double angle(int shield) {
        int until = releasedAt < 0 ? currentTicks : releasedAt;
        return Math.PI * 2 * shield / SHIELDS + Math.max(0, until - TURNS_FROM) * 0.01;
    }

    /** Where a shield stands, looking outwards. */
    private Location place(int shield) {
        Vector out = new Vector(Math.cos(angle(shield)), 0, Math.sin(angle(shield)));
        return center.clone().add(out.clone().multiply(outerRadius - 0.3)).setDirection(out);
    }

    private int nearestShield(Vector out) {
        double share = (Math.atan2(out.getZ(), out.getX()) - angle(0)) / (Math.PI * 2);
        return Math.min((int) Math.floorMod(Math.round(share * SHIELDS), (long) SHIELDS), Math.max(0, shields.size() - 1));
    }

    /** Shields and wheel draw back at once, the blow follows. */
    private void release() {
        releasedAt = currentTicks;
        shields.forEach(shield -> shield.play("burst", BURST_TICKS, "idle"));
        poseWheel(-0.6, 1.15f, WINDUP - FALL_TICKS);
        keepAliveTicks = releasedAt + BURST_TICKS;
        SkillSound.play(center, "guardian/aegis", 1.6f, 1.5f);
    }

    @Override
    public boolean recast() {
        if (ended || center == null) return false;
        if (currentTicks >= EARLIEST && releasedAt < 0) release();
        return true;
    }

    @Override
    public Recast recastState() {
        if (ended || releasedAt >= 0 || center == null) return Recast.OVER;
        return currentTicks >= EARLIEST ? Recast.READY : Recast.SOON;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (ended || center == null) return;
        show();
        if (currentTicks == 1 && releasedAt < 0) poseWheel(0, 1, OPEN_TICKS);
        if (releasedAt >= 0 && currentTicks == releasedAt + WINDUP - FALL_TICKS) poseWheel(WHEEL_HEIGHT - 0.6, 1.3f, FALL_TICKS);
        stopProjectiles();
        repel();
        if (currentTicks > 0 && currentTicks % 40 == 0) heal(0.25);
        if (releasedAt < 0 && currentTicks >= sanctuaryDuration - 1 - WINDUP) release();
        if (releasedAt >= 0 && currentTicks >= releasedAt + WINDUP) end();
    }

    private void show() {
        // One after the other, so that they hit the ground around the circle.
        if (shields.size() < SHIELDS && releasedAt < 0) shields.add(model("aegis_shield", place(shields.size()), MODEL_SIZE));
        if (currentTicks > TURNS_FROM) {
            for (int i = 0; i < shields.size(); i++) shields.get(i).move(place(i));
        }
    }

    private void stopProjectiles() {
        for (Projectile shot : center.getNearbyEntitiesByType(Projectile.class, outerRadius + 1.5)) {
            if (!(shot.getShooter() instanceof LivingEntity shooter) || !Spellbook.canAttack(caster, shooter) || shot.isOnGround()) continue;
            stopped(shot.getLocation());
            shot.remove();
        }
    }

    private void stopped(Location at) {
        charge = Math.min(maximumCharge, charge + chargePerStop);
        Vector out = at.toVector().subtract(center.toVector());
        SkillModel.ring(look, at, out.lengthSquared() < 0.01 ? new Vector(0, 1, 0) : out, THEME, 0.3f, 2f, 7);
        // What was stopped goes up into the wheel and lights its rays.
        SkillModel.flash(look, at, center.clone().add(0, WHEEL_HEIGHT, 0).toVector(), THEME, "beam_twist", 0.3f, 7);
        lit = (int) Math.round(RAYS * charge / maximumCharge);
        if (releasedAt < 0) {
            poseWheel(0, 1, 4);
            int nearest = nearestShield(out);
            if (currentTicks - nearest > 16) shields.get(nearest).play("catch", 12, "idle");
        }
        SkillSound.play(at, "guardian/block", 1f, 0.8f + 0.5f * (float) (charge / maximumCharge));
    }

    /** Whoever is caught inside or enters is thrown out once. Coming in again is a choice. */
    private void repel() {
        for (LivingEntity enemy : enemies(center, outerRadius, 4)) {
            if (!repelled.add(enemy)) continue;
            stopped(middle(enemy));
            if (BossControl.apply(caster, enemy, 20)) continue;
            Vector out = enemy.getLocation().toVector().subtract(center.toVector()).setY(0);
            if (out.lengthSquared() < 0.01) out = new Vector(1, 0, 0);
            Spellbook.push(caster, enemy, out.normalize().multiply(enemy instanceof Player ? 0.6 : 1.0).setY(0.25));
        }
    }

    private void heal(double share) {
        for (LivingEntity ally : center.getNearbyLivingEntities(innerRadius, 4, innerRadius, this::isAlly)) {
            double heal = Math.min(ally.getMaxHealth() * 0.5,
                    byHealth(Spellbook.getRangedValue(data, caster, ally, Attribute.STAT_HEALINGPOWER, healMin, healMax, "heal"))) * share;
            CombatSourceContext.heal(this, ally, HealingContext.isPlayerCombat(caster, ally) ? heal * 0.65 : heal);
            showHeal(ally);
        }
    }

    private void end() {
        if (ended) return;
        ended = true;
        light.close();
        innerArea.close();
        outerArea.close();
        keepAliveTicks = releasedAt + BURST_TICKS;
        hub.remove();
        core.remove();
        promise.end();
        rays.forEach(ItemDisplay::remove);
        SkillModel.scatter(look, center.clone().add(0, 1, 0), null, THEME, "star", 10, outerRadius * 0.8, 1, 0.6f, 13);
        telegraphCircle(center, outerRadius).volume(TelegraphVolume.SUNBURST).strike(18).show();
        SkillSound.play(center, "guardian/collapse", 2f, 0.75f);
        for (LivingEntity enemy : enemies(center, outerRadius, 5)) {
            double damage = Spellbook.getVariedAttributeBasedDamage(data, caster, enemy, true, Attribute.ADVANTAGE_MAGICAL, "blast") * (1 + charge);
            CombatSourceContext.runSpell(this, () -> enemy.damage(damage, caster, PDamageType.MAGIC));
            if (BossControl.apply(caster, enemy, 40)) continue;
            Vector out = enemy.getLocation().toVector().subtract(center.toVector()).setY(0);
            if (out.lengthSquared() < 0.01) out = new Vector(1, 0, 0);
            Spellbook.push(caster, enemy, out.normalize().multiply(blastPush * (1 + 0.5 * charge) * (enemy instanceof Player ? 0.6 : 1)).setY(0.35));
        }
        heal(0.4 + 0.4 * charge);
    }

    /** Comes before everything that treats this as a death. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player saved = event.getEntity();
        if (rescueUsed || ended || saved.getWorld() != center.getWorld() || !isAlly(saved)
                || saved.getLocation().distance(center) > resurrectionRange) return;
        event.setCancelled(true);
        rescueUsed = true;
        promise.burst();
        // Whatever brought them down would do it again with its next tick.
        for (SpellEffect effect : List.copyOf(saved.getEffects())) {
            if (!effect.data.isPositive()) saved.removeEffect(effect.data);
        }
        if (saved.getLocation().distance(center) > innerRadius) saved.teleport(center);
        saved.setHealth(Math.max(1, saved.getMaxHealth() * 0.2));
        SkillModel.flash(look, saved.getLocation(), saved.getLocation().toVector().add(new Vector(0, 9, 0)), THEME, "beam", 1.5f, 13);
        SkillModel.pop(look, middle(saved), THEME, "shell", 0.5f, 2.8f, 9);
        SkillModel.scatter(look, middle(saved), new Vector(0, 1, 0), THEME, "star", 7, 2.2, 1, 0.5f, 13);
        SkillSound.play(saved, "guardian/rescue", 1.4f, 1f);
    }

    @Override
    protected void cleanup() {
        if (light != null) light.close();
        if (innerArea != null) innerArea.close();
        if (outerArea != null) outerArea.close();
        if (promise != null && !ended) promise.remove();
        SpellListeners.unregister(this);
        if (ended) {
            // They are gone with the blow and must not go away a second time.

            shields.forEach(SkillProp::remove);
        }
        super.cleanup();
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(byHealth(Spellbook.getRangedValue(data, caster, Attribute.STAT_HEALINGPOWER, healMin, healMax, "heal")), ATTR_HEALING_POWER_COLOR));
        placeholderNames.add("heal");
    }
}
