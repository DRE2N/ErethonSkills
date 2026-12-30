package de.erethon.spellbook.spells.assassin;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellCaster;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.events.ItemProjectileHitEvent;
import de.erethon.spellbook.utils.ItemProjectile;
import de.erethon.spellbook.utils.SpellListeners;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.List;

public class DaggerStorm extends AssassinBaseSpell implements Listener {

    private final int daggers = data.getInt("daggers", 5);
    private final int divergence = data.getInt("divergence", 5);
    private final float speed = (float) data.getDouble("speed", 3.0);

    public double damageMultiplier = 1.0;

    public DaggerStorm(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 2;
        keepAliveTicks = duration * 20;
    }

    @Override
    public void onReady() {
        SpellListeners.register(this);
    }


    @Override
    protected void onTick() {
        Vector dir = caster.getEyeLocation().getDirection();
        for (int i = 0; i <= daggers; i++) {
            ItemProjectile projectile = new ItemProjectile(new ItemStack(Material.IRON_SWORD), caster.getEyeLocation().getX(), caster.getEyeLocation().getY(), caster.getEyeLocation().getZ(), caster.getWorld(), this);
            projectile.shoot(dir.getX(), dir.getY(), dir.getZ(), speed, divergence);
        }
    }

    @Override
    protected void cleanup() {
        super.cleanup();
        SpellListeners.unregisterLater(this, lingerTicks());
    }

    @Override
    protected int lingerTicks() {
        return 200; // The last daggers still fly
    }

    @EventHandler
    private void onHit(ItemProjectileHitEvent event) {
        if (event.getSpell() == this) {
            if (event.getHitEntity() instanceof LivingEntity entity) {
                if (entity == caster || !Spellbook.canAttack(caster, entity)) {
                    return;
                }
                entity.damage(Spellbook.getVariedAttributeBasedDamage(data, caster, entity, false, Attribute.ADVANTAGE_PHYSICAL) * damageMultiplier, caster, PDamageType.PHYSICAL);
                triggerTraits(entity);
            }
        }
    }

    @Override
    public List<Component> getPlaceholders(SpellCaster c) {
        spellAddedPlaceholders.add(Component.text(daggers, VALUE_COLOR));
        placeholderNames.add("daggers");
        spellAddedPlaceholders.add(Component.text(divergence, VALUE_COLOR));
        placeholderNames.add("divergence");
        spellAddedPlaceholders.add(Component.text(speed, VALUE_COLOR));
        placeholderNames.add("speed");
        spellAddedPlaceholders.add(Component.text(Spellbook.getVariedAttributeBasedDamage(data, caster, caster, false, Attribute.ADVANTAGE_PHYSICAL) * damageMultiplier, ATTR_PHYSICAL_COLOR));
        return super.getPlaceholders(caster);
    }
}
