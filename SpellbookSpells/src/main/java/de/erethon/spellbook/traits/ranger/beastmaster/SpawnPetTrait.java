package de.erethon.spellbook.traits.ranger.beastmaster;

import de.erethon.spellbook.utils.SpellbookFeedback;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.events.PetDeathEvent;
import de.erethon.spellbook.events.PetSpawnEvent;
import de.erethon.spellbook.spells.ranger.beastmaster.pet.RangerPet;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

public class SpawnPetTrait extends SpellTrait implements Listener {

    private final double attributeModifier = data.getDouble("attributeModifier", 0.8);
    private final long petRespawnDelay = data.getInt("petRespawnDelay", 6000);

    private RangerPet pet;
    private long deathTime = 0;

    public SpawnPetTrait(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @Override
    protected void onAdd() {
        spawn();
        SpellListeners.register(this);
    }

    public void spawn() {
        pet = new RangerPet(caster, caster.getWorld());
        pet.teleport(caster.getLocation().getBlockX(), caster.getLocation().getBlockY(), caster.getLocation().getBlockZ());
        pet.setScaledAttributes(attributeModifier);
        pet.addToWorld();
        Spellbook.getInstance().getPetLookup().add(caster, pet);
        PetSpawnEvent event = new PetSpawnEvent(pet);
        Bukkit.getPluginManager().callEvent(event);
    }

    @Override
    protected void onRemove() {
        SpellListeners.unregister(this);
        pet.remove();
        Spellbook.getInstance().getPetLookup().remove(caster);
    }

    @Override
    public double onAttack(LivingEntity target, double damage, PDamageType type) {
        if (pet.isShouldAttackAutomatically()) {
            pet.makeAttack(target);
        }
        return super.onAttack(target, damage, type);
    }

    @Override
    protected void onTick() {
        if (pet == null && System.currentTimeMillis() > deathTime + petRespawnDelay) {
            spawn();
        }
    }

    @EventHandler
    public void onPetDeath(PetDeathEvent event) {
        if (event.getPet() != pet) return;
        SpellbookFeedback.send(caster, "<#ff0000>Dein Begleiter ist gestorben!");
        pet = null;
        deathTime = System.currentTimeMillis();
    }
}
