package de.erethon.spellbook.combat;

import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.api.SpellEffectAddEvent;
import de.erethon.spellbook.api.SpellEffectRemoveEvent;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookFeedback;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Keeps players from being held for good. After a stun, fear or other hard control ended, players cannot put the next
 * one on that player for a while, and they cannot keep one running without end by adding to it. Creatures are not
 * held back by this, so that what a boss does stays reliable, and they are not protected by it either.
 */
public final class ControlImmunity implements Listener {

    /**
     * @param minTicks   the shortest time without control
     * @param maxTicks   the longest time without control. 0 switches it off
     * @param chainTicks how long players can keep one control running by adding to it
     */
    record Settings(int minTicks, int maxTicks, int chainTicks) {
    }

    /** What one player went through. It knows nothing of the server, only ticks. */
    static final class Record {
        private long since = -1;
        private long immuneUntil;

        /** @param left how long the control lasts that is running now, or 0 if there is none */
        boolean refuses(long now, int left, Settings settings) {
            if (now < immuneUntil) return true;
            return left > 0 && since >= 0 && now - since + left >= settings.chainTicks();
        }

        void begins(long now, int left) {
            if (left <= 0 || since < 0) since = now;
        }

        /** @return how long the player is free of control now: as long as it lasted, within the limits */
        int ends(long now, Settings settings) {
            long lasted = since < 0 ? 0 : now - since;
            since = -1;
            int window = settings.maxTicks() <= 0 ? 0 : (int) Math.clamp(lasted, settings.minTicks(), Math.max(settings.minTicks(), settings.maxTicks()));
            immuneUntil = now + window;
            return window;
        }
    }

    private final Settings settings;
    private final Map<UUID, Record> records = new HashMap<>();

    public ControlImmunity() {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new File("spellbook.yml"));
        settings = new Settings((int) (config.getDouble("control.immunityMinSeconds", 2) * 20),
                (int) (config.getDouble("control.immunityMaxSeconds", 6) * 20),
                (int) (config.getDouble("control.maxChainSeconds", 5) * 20));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAdd(SpellEffectAddEvent event) {
        if (!event.getData().isHardControl() || !(event.getTarget() instanceof Player player)) return;
        Record record = records.computeIfAbsent(player.getUniqueId(), id -> new Record());
        long now = Bukkit.getCurrentTick();
        int left = controlLeft(player, null);
        LivingEntity caster = event.getCaster();
        if (caster instanceof Player && caster != player && record.refuses(now, left, settings)) {
            event.setCancelled(true);
            // Otherwise the skill would seem to have done nothing for no reason.
            SpellbookFeedback.send(caster, SpellbookCommonMessages.TARGET_IMMUNE);
            return;
        }
        record.begins(now, left);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRemove(SpellEffectRemoveEvent event) {
        if (!event.getData().isHardControl() || !(event.getTarget() instanceof Player player)) return;
        Record record = records.get(player.getUniqueId());
        // Another control may still hold them. The time without starts when the last one is over.
        if (record == null || controlLeft(player, event.getEffect()) > 0) return;
        if (record.ends(Bukkit.getCurrentTick(), settings) > 0) {
            SpellbookFeedback.send(player, SpellbookCommonMessages.CONTROL_IMMUNE);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        records.remove(event.getPlayer().getUniqueId());
    }

    /** @return the longest time a hard control still holds the player, apart from the one that is going */
    private static int controlLeft(Player player, SpellEffect going) {
        int left = 0;
        for (SpellEffect effect : player.getEffects()) {
            if (effect != going && effect.data.isHardControl()) left = Math.max(left, effect.getTicksLeft());
        }
        return left;
    }
}
