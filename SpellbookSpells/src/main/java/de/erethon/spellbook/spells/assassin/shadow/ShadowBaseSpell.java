package de.erethon.spellbook.spells.assassin.shadow;

import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.assassin.AssassinBaseSpell;
import org.bukkit.entity.LivingEntity;

public class ShadowBaseSpell extends AssassinBaseSpell {

    public static final String THEME = "shadow";

    public ShadowBaseSpell(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
    }
}
