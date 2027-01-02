package de.erethon.spellbook.spells.assassin.shadow;

import io.papermc.paper.event.player.PlayerArmSwingEvent;
import de.erethon.spellbook.combat.Impact;
import org.bukkit.util.Vector;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.vfx.Hidden;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The caster vanishes, heals and runs faster, while an echo stays behind and draws the enemies. Attacking or casting
 * another skill ends it. A hit shows the outline of the caster for a moment, and enemies who stand
 * close see a shimmer. Allies still see what the caster wears. The first blow with the weapon is a lunge that counts as from behind and throws off balance.
 * The effects expire even if the cleanup of the spell is interrupted.
 */
public class ShadowCloak extends ShadowBaseSpell implements Listener {

    private static final double USUAL_REACH = 3;
    private static final int GLIMMER_INTERVAL = 8, GLIMMER_TICKS = 6;
    private static final double LUNGE = 1.9;
    /** The skill that ended the cloak may still need some ticks for its blow. */
    private static final int AFTERWARDS = 12;
    private static final int LUNGE_TICKS = 5;
    private static final Map<UUID, ShadowCloak> ACTIVE_CLOAKS = new HashMap<>();

    private final double baseHealing = data.getDouble("baseHealing", 18);
    private final double healingPowerCoefficient = data.getDouble("healingPowerCoefficient", 0.35);
    private final double playerCombatHealingMultiplier = data.getDouble("playerCombatHealingMultiplier", 0.6);
    private double pulseHealing;
    private double laterPulseMultiplier = 1.0;
    private int pulses;
    private PotionEffect previousInvisible;
    private PotionEffect previousGlowing;
    private boolean active;
    private final double decoyRadius = data.getDouble("decoyRadius", 16);
    private final EffectData speed = Spellbook.getEffectData("Speed");
    private final double glimmerRange = data.getDouble("glimmerRange", 4);
    private final int outlineTicks = data.getInt("outlineTicks", 10);
    private final double lungeReach = data.getDouble("lungeReach", 5.5);
    private final double lungeDamage = data.getDouble("lungeDamage", 1.2);
    private LivingEcho decoy;
    private LivingEntity prey;
    private int lungeEnd;
    private boolean struck;
    private boolean quickened;
    private ItemDisplay outline;
    private int outlineUntil;

    public ShadowCloak(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = duration * 20;
    }

    @Override
    protected boolean onPrecast() {
        ShadowCloak existing = ACTIVE_CLOAKS.get(caster.getUniqueId());
        return (existing == null || !existing.active) && super.onPrecast();
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        active = true;
        ACTIVE_CLOAKS.put(caster.getUniqueId(), this);
        previousInvisible = caster.getPotionEffect(PotionEffectType.INVISIBILITY);
        previousGlowing = caster.getPotionEffect(PotionEffectType.GLOWING);
        // Repair flags left behind by the old Cloak implementation on an existing character.
        if (previousInvisible == null && caster.isInvisible()) caster.setInvisible(false);
        if (previousGlowing == null && caster.isGlowing()) caster.setGlowing(false);
        // Potion effects expire on their own if the spell instance stops ticking unexpectedly.
        caster.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, keepAliveTicks, 0, true, false, false));
        caster.removePotionEffect(PotionEffectType.GLOWING);
        Hidden.fromOthers(caster);
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), this::endCloak,
                keepAliveTicks);
        double healingPower = caster.getAttribute(Attribute.STAT_HEALINGPOWER) == null ? 0
                : Math.max(0, Math.min(80, caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue()));
        double totalHealing = Spellbook.byHealth(caster, baseHealing + healingPower * healingPowerCoefficient);
        if (HealingContext.isPlayerCombat(caster)) {
            totalHealing *= playerCombatHealingMultiplier;
        }
        pulseHealing = Math.min(caster.getMaxHealth() * 0.3, totalHealing) / 4.0;
        laterPulseMultiplier = 1.0;
        pulses = 1;
        caster.heal(pulseHealing);
        Unseen.grant(caster, null, keepAliveTicks);
        SpellListeners.register(this);
        // Speed from somebody else stays when the cloak ends.
        quickened = !caster.hasEffect(speed);
        caster.addEffect(caster, speed, keepAliveTicks, 1);
        // Two shadows part where the caster vanished. Anything that stays with them would give them away.
        SkillSound.play(caster.getLocation(), "shadow/cloak", 0.9f, 1f);
        Silhouette.split(look, caster.getLocation(), forward(), 9);
        SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, 3.4f, 0.4f, 9);
        SkillModel.scatter(look, middle(caster), new Vector(0, 1, 0), THEME, "shard", 7, 1.8, 1, 0.6f, 12);
        leaveDecoy();
        return true;
    }

    private void leaveDecoy() {
        LivingEcho echo = LivingEcho.of(caster);
        if (echo == null) {
            echo = decoy = LivingEcho.summon(caster, caster.getLocation());
        } else {
            echo.moveTo(caster.getLocation());
        }
        LivingEntity body = echo.body();
        for (Mob mob : caster.getLocation().getNearbyEntitiesByType(Mob.class, decoyRadius)) {
            // Those who find the caster anyway may turn back at once.
            if (mob.getTarget() == caster) mob.setTarget(body);
        }
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (prey != null) {
            lunge();
            return;
        }
        // Others may come close, or back from another world.
        if (active && currentTicks % 2 == 0) Hidden.fromOthers(caster);
        if (active) showTraces();
        if (currentTicks % 15 != 0 || pulses >= 4) return;
        pulses++;
        caster.heal(pulseHealing * laterPulseMultiplier);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() == caster && event.getFinalDamage() > 0) {
            laterPulseMultiplier = Math.max(0.35, laterPulseMultiplier * 0.6);
            // Something that only ticks on would show them all the time.
            if (active && !CombatSourceContext.isOverTime()) {
                if (currentTicks >= outlineUntil) SkillSound.playTo(caster, "shadow/fade", 0.8f, 1.4f);
                outlineUntil = currentTicks + outlineTicks;
            }
        }
    }

    /** How enemies can still find the caster. */
    private void showTraces() {
        if (currentTicks < outlineUntil) {
            if (outline == null) {
                outline = trackVfx(Silhouette.outline(look, caster.getLocation()));
                if (caster instanceof Player player) SkillVfx.hideFrom(outline, player);
            }
            SkillVfx.move(outline, Silhouette.chest(caster.getLocation()));
            return;
        }
        removeOutline();
        if (currentTicks % GLIMMER_INTERVAL != 0) return;
        for (Player enemy : caster.getLocation().getNearbyPlayers(glimmerRange)) {
            if (enemy != caster && Spellbook.canAttack(caster, enemy)) Silhouette.glimmer(look, caster.getLocation(), enemy, GLIMMER_TICKS);
        }
    }

    private void removeOutline() {
        if (outline != null) outline.remove();
        outline = null;
    }

    private double weaponReach() {
        AttributeInstance reach = caster.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        return reach == null ? USUAL_REACH : reach.getValue();
    }

    /** A blow into the air becomes a lunge if somebody stands a bit further away. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerArmSwingEvent event) {
        if (event.getPlayer() != caster || event.getHand() != EquipmentSlot.HAND || !active || prey != null) return;
        LivingEntity enemy = aimed(lungeReach, 20);
        if (enemy == null || caster.getEyeLocation().distance(middle(enemy)) - enemy.getWidth() / 2 < weaponReach()) return;
        prey = enemy;
        lungeEnd = currentTicks + LUNGE_TICKS;
        keepAliveTicks = Math.max(keepAliveTicks, lungeEnd + 2);
        endCloak();
        highSteps(true);
        SkillModel.ring(look, middle(caster), forward(), THEME, 0.4f, 2f, 6);
        SkillSound.play(caster, "shadow/jump", 0.9f, 0.9f);
        rush(prey, 1.2, LUNGE);
    }

    private void lunge() {
        if (struck) return;
        boolean there = prey.isValid() && !prey.isDead() && prey.getWorld() == caster.getWorld();
        if (there && !rush(prey, 1.2, LUNGE) && currentTicks < lungeEnd) return;
        struck = true;
        highSteps(false);
        if (there && middle(prey).distance(caster.getEyeLocation()) - prey.getWidth() / 2 <= USUAL_REACH + 0.5) {
            caster.setVelocity(caster.getVelocity().multiply(0.3));
            double damage = caster.getAttribute(Attribute.ADVANTAGE_PHYSICAL).getValue() * lungeDamage;
            if (deal(prey, Spellbook.getVariedDamage(damage, caster, true), PDamageType.PHYSICAL)) {
                strikeFromCloak(prey);
                Unseen.spend(caster);
            }
        }
        endSpell();
    }

    private void strikeFromCloak(LivingEntity enemy) {
        Vector way = middle(enemy).subtract(caster.getEyeLocation()).toVector();
        stab(look, caster, middle(enemy), way, 1.5);
        SkillModel.cut(look, middle(enemy), way, THEME, "slash", 3.4f, 0, 7);
        SkillModel.ring(look, middle(enemy), way, THEME, 0.2f, 2.6f, 7);
        SkillSound.play(enemy, "shadow/backstab", 1f, 1.1f);
        Impact.MEDIUM.land(caster, enemy, way, null);
        openings().throwOff(caster, enemy);
    }

    @Override
    public double onAttack(LivingEntity target, double damage, PDamageType type) {
        if (active) {
            // This is before the hit lands. Afterwards the health tells whether it did.
            double before = target.getHealth() + target.getAbsorptionAmount();
            Bukkit.getScheduler().runTask(Spellbook.getInstance().getImplementer(), () -> {
                if (target.isValid() && caster.isValid() && target.getWorld() == caster.getWorld()
                        && target.getHealth() + target.getAbsorptionAmount() < before) strikeFromCloak(target);
            });
        }
        end();
        return super.onAttack(target, damage, type);
    }

    /** Whoever comes back is a new player for the server, and would stay hidden. */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (event.getPlayer() == caster) end();
    }

    @Override
    protected boolean keepsCloak() {
        return true;
    }

    /** Ends the cloak of a caster, if they wear one. */
    public static void reveal(LivingEntity caster) {
        ShadowCloak cloak = ACTIVE_CLOAKS.get(caster.getUniqueId());
        if (cloak != null) cloak.end();
    }

    private void end() {
        endSpell();
        endCloak();
    }

    private void endCloak() {
        if (!active) return;
        active = false;
        Hidden.end(caster);
        ACTIVE_CLOAKS.remove(caster.getUniqueId(), this);
        Unseen.grant(caster, null, AFTERWARDS);
        if (decoy != null) decoy.vanish();
        removeOutline();
        if (quickened) caster.removeEffect(speed);
        caster.removePotionEffect(PotionEffectType.INVISIBILITY);
        if (previousInvisible != null && previousInvisible.getDuration() > currentTicks) {
            caster.addPotionEffect(previousInvisible.withDuration(previousInvisible.getDuration() - currentTicks));
        }
        if (previousGlowing != null && previousGlowing.getDuration() > currentTicks) {
            caster.addPotionEffect(previousGlowing.withDuration(previousGlowing.getDuration() - currentTicks));
        }
        if (caster.isValid()) {
            SkillModel.pop(look, middle(caster), THEME, "shell", 2.6f, 0.2f, 7);
            SkillModel.scatter(look, middle(caster), null, THEME, "shard", 8, 1.6, 1, 0.5f, 10);
            SkillSound.play(caster, "shadow/fade", 0.7f, 1.2f);
        }
    }

    @Override
    protected void cleanup() {
        SpellListeners.unregister(this);
        endCloak();
        super.cleanup();
    }
}
