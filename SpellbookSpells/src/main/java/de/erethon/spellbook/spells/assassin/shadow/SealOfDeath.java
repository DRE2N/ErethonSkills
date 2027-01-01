package de.erethon.spellbook.spells.assassin.shadow;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.utils.SpellListeners;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookFeedback;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Seals an enemy. For a few seconds the seal remembers a share of all the damage the caster deals to them, then shadows
 * strike from all sides and deal it again. Pressing the key again ends it early.
 */
public class SealOfDeath extends ShadowBaseSpell implements Listener, Recastable {

    private static final int EARLIEST = 15;
    private static final int STRIKE_TICKS = 9;
    private static final int BLADES = 6;

    private final int reach = data.getInt("range", 16);
    private final int sealTicks = data.getInt("sealTicks", 80);
    private final double storedShare = data.getDouble("storedShare", 0.4);
    private final double storedLimit = data.getDouble("storedLimit", 1.5);
    private final double splashRadius = data.getDouble("splashRadius", 4);
    private final double splashMultiplier = data.getDouble("splashMultiplier", 0.5);

    private final List<ItemDisplay> blades = new ArrayList<>();
    private Telegraph seal;
    private double stored;
    private int strikeAt;
    private boolean striking;

    public SealOfDeath(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        strikeAt = sealTicks;
        keepAliveTicks = sealTicks + STRIKE_TICKS + 12;
    }

    @Override
    protected boolean onPrecast() {
        target = aimed(reach, 12);
        if (target == null) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET);
            return false;
        }
        return super.onPrecast();
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        seal = telegraphCircle(target.getLocation(), 2.2).volume(TelegraphVolume.SKULL).follow(target).lasting(sealTicks).timer().show();
        SkillSound.play(target, "shadow/seal", 1.6f, 1f);
        SkillModel.ring(look, middle(), new Vector(0, 1, 0), THEME, 5f, 0.6f, 9);
        for (int i = 0; i < BLADES; i++) {
            blades.add(trackVfx(SkillModel.spawn(look, place(i, 3), THEME, "dagger", new Vector3f(0.05f), inwards(i))));
        }
        SpellListeners.register(this);
        return true;
    }

    @Override
    public boolean recast() {
        if (seal == null || striking) return seal != null && currentTicks < keepAliveTicks;
        if (currentTicks >= EARLIEST) strikeAt = currentTicks;
        return true;
    }

    @Override
    public Recast recastState() {
        if (seal == null || striking) return Recast.OVER;
        return currentTicks >= EARLIEST ? Recast.READY : Recast.SOON;
    }

    private Location middle() {
        return target.getLocation().add(0, target.getHeight() * 0.55, 0);
    }

    private double angle(int blade) {
        return Math.PI * 2 * blade / BLADES + currentTicks * 0.06;
    }

    private Vector out(int blade) {
        double angle = angle(blade);
        return new Vector(Math.cos(angle), 0.35 * (blade % 2 == 0 ? 1 : -0.4), Math.sin(angle)).normalize();
    }

    private Location place(int blade, double distance) {
        return middle().add(out(blade).multiply(distance));
    }

    private Quaternionf inwards(int blade) {
        return SkillVfx.projectileRotation(out(blade).multiply(-1));
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (blades.isEmpty()) return;
        if (!target.isValid() || target.isDead() || target.getWorld() != caster.getWorld() || !caster.isValid()) {
            endSpell();
            return;
        }
        if (!striking) {
            // One blade after the other appears around the enemy and shows how much the seal holds.
            float held = (float) Math.min(1, stored / limit());
            for (int i = 0; i < BLADES; i++) {
                float grown = Math.clamp((currentTicks - i * 3) / 8f, 0, 1) * (0.9f + 0.9f * held);
                SkillVfx.move(blades.get(i), place(i, 2.6));
                SkillModel.pose(blades.get(i), new Vector3f(), new Vector3f(grown), inwards(i), 1);
            }
            if (currentTicks >= strikeAt) {
                striking = true;
                strikeAt = currentTicks;
                if (seal != null) seal.close();
                SkillSound.play(target, "shadow/burst", 2f, 1f);
            }
            return;
        }
        int age = currentTicks - strikeAt;
        double distance = age <= 4 ? 2.6 + 0.35 * age : Math.max(0, 4 - 4.0 * (age - 4) / (STRIKE_TICKS - 4));
        for (int i = 0; i < BLADES; i++) SkillVfx.move(blades.get(i), place(i, distance));
        if (age >= STRIKE_TICKS) {
            burst();
            endSpell();
        }
    }

    private double limit() {
        return Math.max(1, Spellbook.getScaledValue(data, caster, target, Attribute.ADVANTAGE_MAGICAL) * storedLimit);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (striking || event.getEntity() != target || event.getDamager() != caster || event.getFinalDamage() <= 0) return;
        double before = stored;
        stored = Math.min(limit(), stored + caster.withoutDealtFactor(HealingContext.withoutPlayerFactor(event, event.getFinalDamage())) * storedShare);
        if (stored > before) SkillSound.playTo(caster, "shadow/ready", 0.5f, 0.8f + 0.7f * (float) (stored / limit()));
    }

    private void burst() {
        Location center = middle();
        double base = Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, Attribute.ADVANTAGE_MAGICAL);
        boolean confirmed = deal(target, base + stored);
        for (ItemDisplay blade : blades) blade.remove();
        blades.clear();
        for (int i = 0; i < 4; i++) {
            double angle = Math.PI * i / 4;
            Vector way = new Vector(Math.cos(angle), i % 2 == 0 ? 0.5 : -0.5, Math.sin(angle)).normalize().multiply(4);
            SkillModel.flash(look, center.clone().subtract(way), center.toVector().add(way), THEME, "beam", 0.7f, 9);
        }
        SkillModel.pop(look, center, THEME, "void", 3.2f, 0.05f, 6);
        SkillModel.pop(look, center, THEME, "shell", 0.6f, (float) splashRadius * 1.9f, 9);
        SkillModel.ring(look, center, new Vector(0, 1, 0), THEME, 0.6f, (float) splashRadius * 2.2f, 11);
        SkillModel.scatter(look, center, null, THEME, "shard", 24, splashRadius, 1, 1f, 12);
        telegraphCircle(target.getLocation(), splashRadius).volume(TelegraphVolume.WAVE).strike(14).show();
        LivingEcho echo = LivingEcho.of(caster);
        if (echo != null) echo.swing(target);
        if (!confirmed) return;
        BossControl.apply(caster, target, 30);
        for (LivingEntity other : center.getNearbyLivingEntities(splashRadius)) {
            if (other == caster || other == target || !Spellbook.canAttack(caster, other)) continue;
            deal(other, (base + stored) * splashMultiplier);
        }
    }

    private boolean deal(LivingEntity enemy, double damage) {
        double before = enemy.getHealth() + enemy.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> enemy.damage(damage, caster, PDamageType.MAGIC));
        return enemy.getHealth() + enemy.getAbsorptionAmount() < before;
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(sealTicks / 20.0, VALUE_COLOR));
        placeholderNames.add("sealSeconds");
        spellAddedPlaceholders.add(Component.text((int) Math.round(storedShare * 100), VALUE_COLOR));
        placeholderNames.add("storedPercent");
    }

    @Override
    protected void cleanup() {
        if (seal != null) seal.close();
        SpellListeners.unregister(this);
        super.cleanup();
    }
}
