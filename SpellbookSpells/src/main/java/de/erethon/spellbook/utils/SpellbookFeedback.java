package de.erethon.spellbook.utils;

import de.erethon.papyrus.telemetry.CastOutcome;
import de.erethon.papyrus.telemetry.Telemetry;
import de.erethon.spellbook.api.SpellCaster;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/** Coordinates temporary Spellbook feedback with persistent combat HUD output. */
public final class SpellbookFeedback {

    private static final long DISPLAY_TIME_MILLIS = 2_000;
    private static final Map<UUID, Long> VISIBLE_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Notice> NOTICES = new ConcurrentHashMap<>();
    private static volatile Predicate<LivingEntity> hudOwner = entity -> false;

    private record Notice(Component message, long visibleUntil) {
    }

    private SpellbookFeedback() {
    }

    /**
     * Lets a combat HUD take over feedback for the entities it draws. Their messages are kept for
     * {@link #notice(Player)} instead of replacing the action bar.
     */
    public static void setHudOwner(Predicate<LivingEntity> owner) {
        hudOwner = owner == null ? entity -> false : owner;
    }

    public static void send(SpellCaster caster, String message) {
        noteProblem(message);
        if (caster instanceof LivingEntity entity) {
            long visibleUntil = System.currentTimeMillis() + DISPLAY_TIME_MILLIS;
            if (hudOwner.test(entity)) {
                NOTICES.put(entity.getUniqueId(), new Notice(MiniMessage.miniMessage().deserialize(message), visibleUntil));
                return;
            }
            entity.sendParsedActionBar(message);
            VISIBLE_UNTIL.put(entity.getUniqueId(), visibleUntil);
        }
    }

    /** These messages are the one place where every skill says why it cannot be used. */
    private static void noteProblem(String message) {
        switch (message) {
            case SpellbookCommonMessages.NO_ENERGY -> Telemetry.castProblem(CastOutcome.NO_ENERGY);
            case SpellbookCommonMessages.ON_COOLDOWN -> Telemetry.castProblem(CastOutcome.COOLDOWN);
            case SpellbookCommonMessages.NO_TARGET, SpellbookCommonMessages.NO_TARGET_BLOCK, SpellbookCommonMessages.TARGET_TOO_FAR,
                 SpellbookCommonMessages.NOT_ENEMY, SpellbookCommonMessages.NOT_FRIENDLY -> Telemetry.castProblem(CastOutcome.NO_TARGET);
            default -> {
            }
        }
    }

    /** The message a combat HUD should show for this player right now, or null. */
    public static Component notice(Player player) {
        Notice notice = NOTICES.get(player.getUniqueId());
        if (notice == null) {
            return null;
        }
        if (notice.visibleUntil() > System.currentTimeMillis()) {
            return notice.message();
        }
        NOTICES.remove(player.getUniqueId(), notice);
        return null;
    }

    public static boolean isVisible(Player player) {
        Long visibleUntil = VISIBLE_UNTIL.get(player.getUniqueId());
        if (visibleUntil == null) {
            return false;
        }
        if (visibleUntil > System.currentTimeMillis()) {
            return true;
        }
        VISIBLE_UNTIL.remove(player.getUniqueId(), visibleUntil);
        return false;
    }
}
