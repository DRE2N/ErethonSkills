package de.erethon.spellbook.combat;

import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Remembers what somebody did last, so that a skill can be different right after another one. */
public final class Combo {

    /** How long a link takes at most, as long as the skill says nothing else. */
    public static final int USUAL_TICKS = 30;
    private static final float TONE_STEP = 0.12f;
    private static final int MOST_TONES = 5;

    private static final class Memory {
        private final Map<Class<?>, Integer> used = new HashMap<>();
        private int lastLink = -1000;
        private int links;
    }

    private static final Map<UUID, Memory> MEMORIES = new HashMap<>();

    private Combo() {
    }

    /** Every cast is noted by itself. Skills also note the second press, or the moment when their dash ends. */
    public static void note(@NotNull LivingEntity caster, @NotNull Class<?> skill) {
        MEMORIES.computeIfAbsent(caster.getUniqueId(), id -> new Memory()).used.put(skill, Bukkit.getCurrentTick());
    }

    /** @return whether the skill was used within the last ticks */
    public static boolean follows(@NotNull LivingEntity caster, @NotNull Class<?> skill, int ticks) {
        Memory memory = MEMORIES.get(caster.getUniqueId());
        Integer at = memory == null ? null : memory.used.get(skill);
        return at != null && Bukkit.getCurrentTick() - at <= ticks;
    }

    /** Like {@link #follows}, but only once: the link is used up. The caster hears it, a step higher each time in a row. */
    public static boolean link(@NotNull LivingEntity caster, @NotNull Class<?> skill, int ticks) {
        if (!follows(caster, skill, ticks)) return false;
        Memory memory = MEMORIES.get(caster.getUniqueId());
        memory.used.remove(skill);
        int now = Bukkit.getCurrentTick();
        memory.links = now - memory.lastLink <= USUAL_TICKS * 2 ? Math.min(MOST_TONES, memory.links + 1) : 0;
        memory.lastLink = now;
        if (caster instanceof Player) SkillSound.playTo(caster, "impact/link", 0.6f, 1 + TONE_STEP * memory.links);
        return true;
    }

    static void forget(UUID id) {
        MEMORIES.remove(id);
    }
}
