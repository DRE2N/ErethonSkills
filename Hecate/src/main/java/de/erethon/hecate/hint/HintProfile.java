package de.erethon.hecate.hint;

import com.google.gson.Gson;
import org.jetbrains.annotations.NotNull;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** What an account has been told already, and whether it wants to be told anything at all. */
public final class HintProfile {

    private static final Gson GSON = new Gson();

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

    public void read(String json) {
        Stored stored = GSON.fromJson(json, Stored.class);
        seen.clear();
        for (String id : stored.seen) {
            Hint hint = Hint.byId(id);
            if (hint != null) {
                seen.add(hint);
            }
        }
        enabled = stored.enabled;
        tutorialDone = stored.tutorialDone;
    }

    public String write() {
        return GSON.toJson(new Stored(enabled, tutorialDone, seen.stream().map(Hint::id).toList()));
    }

    private record Stored(boolean enabled, boolean tutorialDone, List<String> seen) {}
}
