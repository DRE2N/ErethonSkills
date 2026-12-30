package de.erethon.spellbook.traits.warrior;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;

public class Frenzy extends SpellTrait implements Listener {

    private final EffectData effectData = Spellbook.getEffectData("FrenzyBuff");
    private final int duration = data.getInt("duration", 240);

    public Frenzy(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @EventHandler(ignoreCancelled = true)
    public void onKill(EntityDeathEvent event) {
        if (event.getEntity().getKiller() == null || event.getEntity().getKiller() != caster) return;
        caster.addEffect(caster, effectData, duration, 1);
    }

    @Override
    protected void onAdd() {
        SpellListeners.register(this);
    }

    @Override
    protected void onRemove() {
        SpellListeners.unregister(this);
    }
}
