package de.erethon.spellbook.spells.vfx;

import de.erethon.papyrus.combat.CombatContext;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;

/**
 * The skill sounds of the pack, named like their files: {@code sharpshooter/full}. The pack has several variants of most
 * of them. Sounds that come again and again at the same place get quieter, so that quick skills and hits on groups do
 * not wear the ear out.
 */
public final class SkillSound {

    /** Everything goes through this, so that skills stay below the world, the voices and the music. */
    private static final float LOUDNESS = 0.6f;
    private static final float PITCH_SPREAD = 0.06f;
    /** The same sound this soon after the last one is the same event for the ear: a hit on a group. */
    private static final int SAME_EVENT_TICKS = 3;
    private static final int REPEAT_TICKS = 50;
    private static final float QUIETEST = 0.4f;
    private static final double SAME_PLACE = 10;
    /** What allies do for themselves should not cover what matters to the listener. */
    private static final float ALLIED = 0.4f;
    /** Sounds reach this far, and farther when they are louder than 1. */
    private static final double REACH = 16;
    /** One runs into the next and the other has to end with the charge, so they keep their pitch and level. */
    private static final Set<String> STEADY = Set.of("sharpshooter/beam_loop", "sharpshooter/charge");

    private static final List<Played> PLAYED = new ArrayList<>();

    private SkillSound() {
    }

    public static void play(Location location, String sound, float volume, float pitch) {
        float level = level(sound, location);
        if (level <= 0) return;
        float pitched = varied(sound, pitch);
        LivingEntity caster = casterOfUnshared();
        if (caster == null) {
            location.getWorld().playSound(location, key(sound), SoundCategory.PLAYERS, volume * level, pitched);
            return;
        }
        forListeners(location, caster, volume * level, (listener, loud) -> listener.playSound(location, key(sound), SoundCategory.PLAYERS, loud, pitched));
    }

    /** Follows the creature while it plays. */
    public static void play(LivingEntity source, String sound, float volume, float pitch) {
        // Whoever does not see the creature would not hear a sound that follows it.
        if (Hidden.isHidden(source)) {
            play(source.getLocation(), sound, volume, pitch);
            return;
        }
        float level = level(sound, source.getLocation());
        if (level <= 0) return;
        float pitched = varied(sound, pitch);
        LivingEntity caster = casterOfUnshared();
        if (caster == null) {
            source.getWorld().playSound(source, key(sound), SoundCategory.PLAYERS, volume * level, pitched);
            return;
        }
        forListeners(source.getLocation(), caster, volume * level, (listener, loud) -> listener.playSound(source, key(sound), SoundCategory.PLAYERS, loud, pitched));
    }

    /** @return who uses the skill that runs right now, or null if allies should hear it in full */
    private static @Nullable LivingEntity casterOfUnshared() {
        CombatSource source = CombatContext.current();
        if (source == null || source.casterId() == null || !(Bukkit.getEntity(source.casterId()) instanceof LivingEntity caster)) return null;
        CombatSource spell = source.causingSpell();
        SpellData skill = spell == null ? null : Spellbook.getSpellData(spell.id());
        return skill == null || SkillLook.isSupport(skill) ? null : caster;
    }

    private static void forListeners(Location at, LivingEntity caster, float volume, BiConsumer<Player, Float> play) {
        double reach = REACH * Math.max(1, volume);
        for (Player listener : at.getWorld().getPlayers()) {
            if (listener.getLocation().distanceSquared(at) > reach * reach) continue;
            play.accept(listener, Spellbook.isAlly(caster, listener) ? volume * ALLIED : volume);
        }
    }

    /** Feedback nobody else needs to hear. */
    public static void playTo(LivingEntity listener, String sound, float volume, float pitch) {
        if (listener instanceof Player player) {
            player.playSound(player, key(sound), SoundCategory.PLAYERS, volume * LOUDNESS, varied(sound, pitch));
        }
    }

    public static void stop(Location around, String sound) {
        for (Player player : around.getWorld().getPlayers()) {
            if (player.getLocation().distanceSquared(around) < 96 * 96) player.stopSound(key(sound), SoundCategory.PLAYERS);
        }
    }

    private static float level(String sound, Location at) {
        if (STEADY.contains(sound)) return LOUDNESS;
        int now = Bukkit.getCurrentTick();
        PLAYED.removeIf(played -> now - played.tick > REPEAT_TICKS);
        int last = -1;
        int repeats = 0;
        for (Played played : PLAYED) {
            if (!played.sound.equals(sound) || played.world != at.getWorld()
                    || square(played.x - at.getX()) + square(played.y - at.getY()) + square(played.z - at.getZ()) > SAME_PLACE * SAME_PLACE) continue;
            repeats++;
            last = Math.max(last, played.tick);
        }
        float level = repeated(last < 0 ? Integer.MAX_VALUE : now - last, repeats);
        if (level > 0) PLAYED.add(new Played(sound, at.getWorld(), at.getX(), at.getY(), at.getZ(), now));
        return level * LOUDNESS;
    }

    /** @return how loud a sound still is that was played this many times lately, 0 if it is not worth playing */
    static float repeated(int ticksSinceLast, int repeats) {
        if (repeats == 0) return 1;
        if (ticksSinceLast < SAME_EVENT_TICKS) return 0;
        return Math.max(QUIETEST, 1 - 0.2f * repeats);
    }

    private static float varied(String sound, float pitch) {
        if (STEADY.contains(sound)) return pitch;
        return pitch * (float) ThreadLocalRandom.current().nextDouble(1 - PITCH_SPREAD, 1 + PITCH_SPREAD);
    }

    private static double square(double value) {
        return value * value;
    }

    private static String key(String sound) {
        return "hecate:skill." + sound.replace('/', '.');
    }

    private record Played(String sound, World world, double x, double y, double z, int tick) {
    }
}
