package de.erethon.spellbook.spells;

import de.erethon.spellbook.utils.SpellListeners;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.Listener;

public abstract class PassiveSpell extends SpellbookSpell implements Listener {

    public PassiveSpell(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = -1;
    }

    @Override
    public void ready() {
        SpellListeners.register(this);
        super.ready();
        if (failed) SpellListeners.unregister(this);
    }

    @Override
    protected void cleanup() {
        SpellListeners.unregister(this);
    }

}

