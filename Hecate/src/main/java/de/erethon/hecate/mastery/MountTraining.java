package de.erethon.hecate.mastery;

import de.erethon.hecate.mastery.MasteryConfig.Effect;
import de.erethon.hecate.mastery.MasteryConfig.Mastery;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.EnumMap;

/** Companion branches use ordinary mastery IDs and points. Only their menu is separate. */
final class MountTraining {
    private static final EnumMap<Steed, Effect[]> BRANCHES = new EnumMap<>(Steed.class);
    static {
        BRANCHES.put(Steed.WYRM, new Effect[]{Effect.WYRM_1, Effect.WYRM_2});
        BRANCHES.put(Steed.RAY, new Effect[]{Effect.RAY_1, Effect.RAY_2});
        BRANCHES.put(Steed.STRIDER, new Effect[]{Effect.STRIDER_1, Effect.STRIDER_2});
        BRANCHES.put(Steed.GEODE, new Effect[]{Effect.GEODE_1, Effect.GEODE_2});
    }

    private final EnumMap<Effect, Mastery> steps = new EnumMap<>(Effect.class);

    MountTraining(MasteryConfig config) {
        for (Mastery step : config.masteries().values()) {
            if (owner(step) != null) steps.put(step.effect(), step);
        }
    }

    static Steed owner(Mastery step) {
        return owner(step.effect());
    }

    static Steed owner(Effect target) {
        for (var entry : BRANCHES.entrySet()) {
            for (Effect effect : entry.getValue()) {
                if (effect == target) return entry.getKey();
            }
        }
        return null;
    }

    static Effect prerequisite(Steed type, Effect effect) {
        Effect first = BRANCHES.get(type)[0];
        return effect == first ? type.unlock : first;
    }

    Mastery step(Steed type, int rank) {
        return steps.get(BRANCHES.get(type)[rank - 1]);
    }

    int rank(MasteryManager.Profile profile, Steed type) {
        int rank = 0;
        for (Effect effect : BRANCHES.get(type)) {
            Mastery step = steps.get(effect);
            if (step == null || !profile.has(step.id())) break;
            rank++;
        }
        return rank;
    }

    // Only completed legacy ranks carry over. Waive their cost until an admin resets them.
    void migrate(YamlConfiguration yaml, MasteryManager.Profile profile) {
        for (Steed type : Steed.values()) {
            int cells = yaml.getStringList("routes." + type.name()).size();
            int earned = cells >= 48 ? 2 : cells >= 16 ? 1 : 0;
            for (int i = 1; i <= earned; i++) {
                Mastery step = step(type, i);
                if (step == null || !profile.unlocked.containsAll(step.requires())) break;
                if (profile.unlocked.add(step.id())) profile.legacyRanks.add(step.id());
            }
        }
    }
}
