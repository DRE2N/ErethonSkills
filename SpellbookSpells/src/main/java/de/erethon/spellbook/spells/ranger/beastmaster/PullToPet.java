package de.erethon.spellbook.spells.ranger.beastmaster;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellCaster;
import de.erethon.spellbook.api.SpellData;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;

import java.util.List;

public class PullToPet extends RangerPetBaseSpell {

    private final int range = data.getInt("range", 4);
    private final double pullStrength = data.getDouble("pullStrength", 0.5);

    public PullToPet(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
    }

    @Override
    public boolean onCast() {
        Location loc = pet.getLocation();
        telegraphCircle(loc, range).volume(TelegraphVolume.VORTEX).gather().strike(12).show();
        for (LivingEntity entity : loc.getNearbyLivingEntities(range)) {
            if (entity == caster) continue;
            if (!Spellbook.canAttack(caster, entity)) continue;
            if (Spellbook.getInstance().isCCImmune(target)) continue;
            Spellbook.push(caster, entity, loc.toVector().subtract(entity.getLocation().toVector()).multiply(pullStrength));
            entity.playSound(Sound.sound(org.bukkit.Sound.ENTITY_ENDERMAN_TELEPORT, Sound.Source.PLAYER, 1, 1));
        }
        return true;
    }

    @Override
    public List<Component> getPlaceholders(SpellCaster c) {
        spellAddedPlaceholders.add(Component.text(range, VALUE_COLOR));
        placeholderNames.add("range");
        return super.getPlaceholders(c);
    }
}