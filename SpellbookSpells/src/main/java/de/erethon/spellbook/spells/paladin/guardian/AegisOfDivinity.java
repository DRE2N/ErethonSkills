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
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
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
 * Everything it stops charges the blast it ends with. Pressing the key again ends it early.
 */
@Controls(Control.KNOCKBACK)
@AllySupport
public class AegisOfDivinity extends GuardianBaseSpell implements Listener, Recastable {

    /** The second press counts from here on, so that a double press does not waste the skill. */
    private static final int EARLIEST = 20;
    private static final int SWORDS = 6;

    private final double innerRadius = data.getDouble("innerRadius", 5);
    private final double outerRadius = data.getDouble("outerRadius", 8);
    private final double resurrectionRange = data.getDouble("resurrectionRange", 8);
    private final double healMin = data.getDouble("healMin", 25);
    private final double healMax = data.getDouble("healMax", 50);
    private final int sanctuaryDuration = data.getInt("sanctuaryDuration", 160);
    private final double chargePerStop = data.getDouble("chargePerStop", 0.12);
    private final double maximumCharge = data.getDouble("maximumCharge", 1.2);
    private final Set<LivingEntity> repelled = new HashSet<>();
    private final List<ItemDisplay> wards = new ArrayList<>();
    private Location center;
    private ItemDisplay dome;
    private ItemDisplay pillar;
    private Telegraph innerArea;
    private Telegraph outerArea;
    private boolean rescueUsed;
    private boolean ended;
    private double charge;
    private float flash;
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
        Bukkit.getPluginManager().registerEvents(this, Spellbook.getInstance().getImplementer());
        center = caster.getLocation();
        innerArea = telegraphCircle(center, innerRadius).volume(TelegraphVolume.SANCTUM).aura().lasting(sanctuaryDuration).show();
        outerArea = telegraphCircle(center, outerRadius).inner(innerRadius).lasting(sanctuaryDuration).timer().show();
        light = carriesLight(outerRadius, () -> center);
        dome = trackVfx(SkillModel.spawn(look, center, THEME, "dome", new Vector3f(0.5f), new Quaternionf()));
        pillar = trackVfx(SkillModel.spawn(look, center.clone().add(0, 9, 0), THEME, "pillar", new Vector3f(18, 0.3f, 0.3f), up()));
        for (int i = 0; i < SWORDS; i++) {
            wards.add(trackVfx(SkillModel.spawn(look, ward(i), THEME, "shield", new Vector3f(0.1f), outwards(i))));
        }
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 1f, (float) outerRadius * 2.3f, 14);
        SkillSound.play(center, "guardian/aegis", 2f, 1f);
        heal(1);
        return true;
    }

    private static Quaternionf up() {
        return SkillVfx.projectileRotation(new Vector(0, 1, 0));
    }

    private Vector out(int ward) {
        double angle = Math.PI * 2 * ward / SWORDS + currentTicks * 0.025;
        return new Vector(Math.cos(angle), 0, Math.sin(angle));
    }

    private Location ward(int ward) {
        return center.clone().add(out(ward).multiply(outerRadius - 0.6)).add(0, 1.4 + 0.15 * Math.sin(currentTicks * 0.1 + ward), 0);
    }

    private Quaternionf outwards(int ward) {
        return SkillVfx.projectileRotation(out(ward));
    }

    @Override
    public boolean recast() {
        if (ended || center == null) return false;
        if (currentTicks >= EARLIEST) end();
        return true;
    }

    @Override
    public Recast recastState() {
        if (ended || center == null) return Recast.OVER;
        return currentTicks >= EARLIEST ? Recast.READY : Recast.SOON;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (ended || center == null) return;
        show();
        stopProjectiles();
        repel();
        if (currentTicks > 0 && currentTicks % 40 == 0) heal(0.25);
        if (currentTicks >= keepAliveTicks - 1) end();
    }

    private void show() {
        float grown = Math.min(1, (currentTicks + 1) / 8f);
        flash = Math.max(0, flash - 0.1f);
        float size = (float) outerRadius * 2 * grown + 0.4f * flash;
        SkillModel.pose(dome, new Vector3f(), new Vector3f(size, size * 0.8f, size), new Quaternionf().rotateY(currentTicks * 0.015f), 1);
        // The pillar shows how much the blast is charged.
        float wide = (float) ((0.5 + 2.2 * charge / maximumCharge) * grown);
        SkillModel.pose(pillar, new Vector3f(), new Vector3f(18, wide, wide), up().rotateX(currentTicks * 0.05f), 1);
        for (int i = 0; i < SWORDS; i++) {
            SkillVfx.move(wards.get(i), ward(i));
            SkillModel.pose(wards.get(i), new Vector3f(), new Vector3f(2f * grown), outwards(i), 1);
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
        flash = 1;
        charge = Math.min(maximumCharge, charge + chargePerStop);
        Vector out = at.toVector().subtract(center.toVector());
        SkillModel.ring(look, at, out.lengthSquared() < 0.01 ? new Vector(0, 1, 0) : out, THEME, 0.3f, 2.6f, 8);
        SkillModel.flash(look, at, center.clone().add(0, 1, 0).toVector(), THEME, "beam_twist", 0.4f, 8);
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
            enemy.setVelocity(out.normalize().multiply(enemy instanceof Player ? 0.6 : 1.0).setY(0.25));
        }
    }

    private void heal(double share) {
        for (LivingEntity ally : center.getNearbyLivingEntities(innerRadius, 4, innerRadius, this::isAlly)) {
            double heal = Math.min(ally.getMaxHealth() * 0.5,
                    Spellbook.byHealth(caster, Spellbook.getRangedValue(data, caster, ally, Attribute.STAT_HEALINGPOWER, healMin, healMax, "heal"))) * share;
            CombatSourceContext.heal(this, ally, HealingContext.isPlayerCombat(caster, ally) ? heal * 0.65 : heal);
            showHeal(ally);
        }
    }

    private void end() {
        if (ended) return;
        ended = true;
        light.close();
        endSpell();
        Location middle = center.clone().add(0, 1, 0);
        float size = (float) outerRadius * 2;
        SkillModel.pop(look, middle, THEME, "shell", 1f, size * 1.1f, 10);
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 1f, size * 1.4f, 13);
        SkillModel.ring(look, center.clone().add(0, 2, 0), new Vector(0, 1, 0), THEME, 1f, size, 10);
        SkillModel.flash(look, center, center.toVector().add(new Vector(0, 18, 0)), THEME, "beam", 2f + 3f * (float) charge, 14);
        SkillModel.scatter(look, middle, null, THEME, "star", 30, outerRadius, 1, 0.9f, 16);
        telegraphCircle(center, outerRadius).volume(TelegraphVolume.WAVE).strike(16).show();
        SkillSound.play(center, "guardian/collapse", 2f, 0.75f);
        for (LivingEntity enemy : enemies(center, outerRadius, 5)) {
            double damage = Spellbook.getVariedAttributeBasedDamage(data, caster, enemy, true, Attribute.ADVANTAGE_MAGICAL, "blast") * (1 + charge);
            CombatSourceContext.runSpell(this, () -> enemy.damage(damage, caster, PDamageType.MAGIC));
            BossControl.apply(caster, enemy, 40);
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
        // Whatever brought them down would do it again with its next tick.
        for (SpellEffect effect : List.copyOf(saved.getEffects())) {
            if (!effect.data.isPositive()) saved.removeEffect(effect.data);
        }
        if (saved.getLocation().distance(center) > innerRadius) saved.teleport(center);
        saved.setHealth(Math.max(1, saved.getMaxHealth() * 0.2));
        SkillModel.flash(look, saved.getLocation(), saved.getLocation().toVector().add(new Vector(0, 12, 0)), THEME, "beam", 2.4f, 16);
        SkillModel.pop(look, middle(saved), THEME, "shell", 0.5f, 4f, 10);
        SkillModel.scatter(look, middle(saved), new Vector(0, 1, 0), THEME, "star", 16, 3, 1, 0.7f, 16);
        SkillSound.play(saved, "guardian/rescue", 1.4f, 1f);
    }

    @Override
    protected void cleanup() {
        if (light != null) light.close();
        if (innerArea != null) innerArea.close();
        if (outerArea != null) outerArea.close();
        HandlerList.unregisterAll(this);
        super.cleanup();
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(Spellbook.byHealth(caster, Spellbook.getRangedValue(data, caster, Attribute.STAT_HEALINGPOWER, healMin, healMax, "heal")), ATTR_HEALING_POWER_COLOR));
        placeholderNames.add("heal");
    }
}
