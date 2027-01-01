package de.erethon.spellbook.effects;

import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.Listener;

public class EventBasedEffect extends SpellEffect implements Listener {

    public EventBasedEffect(EffectData data, LivingEntity caster, LivingEntity target, int duration, int stacks) {
        super(data, caster, target, duration, stacks);
    }

    private boolean listening;

    @Override
    public void onApply() {
        // This is called again whenever the effect is added to someone who already has it.
        if (listening) return;
        listening = true;
        SpellListeners.register(this);
    }

    @Override
    public void onRemove() {
        listening = false;
        SpellListeners.unregister(this);
    }
}
