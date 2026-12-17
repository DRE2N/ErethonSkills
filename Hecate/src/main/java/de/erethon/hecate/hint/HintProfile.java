package de.erethon.hecate.hint;

import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** What an account has been told already, and whether it wants to be told anything at all. */
public final class HintProfile {

    private final Set<Hint> seen = EnumSet.noneOf(Hint.class);
    private boolean enabled = true;
    private boolean tutorialDone;

    public boolean hasSeen(@NotNull Hint hint) {
        return seen.contains(hint);
    }

    public @NotNull List<Hint> seen() {
        return List.copyOf(seen);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isTutorialDone() {
        return tutorialDone;
    }

    boolean markSeen(Hint hint) {
        return seen.add(hint);
    }

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    void setTutorialDone(boolean tutorialDone) {
        this.tutorialDone = tutorialDone;
    }

    void forgetHints() {
        seen.clear();
    }

    void copyFrom(HintProfile other) {
        seen.addAll(other.seen);
        enabled = other.enabled;
        tutorialDone = other.tutorialDone;
    }

    void read(YamlConfiguration yaml) {
        for (String id : yaml.getStringList("seen")) {
            Hint hint = Hint.byId(id);
            if (hint != null) {
                seen.add(hint);
            }
        }
        enabled = yaml.getBoolean("enabled", true);
        tutorialDone = yaml.getBoolean("tutorialDone", false);
    }

    YamlConfiguration write() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("enabled", enabled);
        yaml.set("tutorialDone", tutorialDone);
        yaml.set("seen", seen.stream().map(Hint::id).toList());
        return yaml;
    }
}
