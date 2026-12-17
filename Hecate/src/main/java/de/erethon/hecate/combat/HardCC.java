package de.erethon.hecate.combat;

import de.erethon.spellbook.api.EffectData;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;

import java.util.List;

/** Spellbook effects that take control away from the target. */
public final class HardCC {

    public static final List<String> EFFECT_IDS = List.of("Stun", "Fear");

    private HardCC() {
    }

    public static boolean isAffected(LivingEntity entity) {
        for (String id : EFFECT_IDS) {
            EffectData effect = Bukkit.getServer().getSpellbookAPI().getLibrary().getEffectByID(id);
            if (effect != null && entity.hasEffect(effect)) {
                return true;
            }
        }
        return false;
    }
}
