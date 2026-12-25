package de.erethon.hecate.ui;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** The line in the description of a skill that says how it controls enemies, in the blue of the break bar. */
public final class ControlLine {

    static final String COLOR = "<#6EC8FF>";

    private ControlLine() {}

    /**
     * @param kind      "spells" or "traits"
     * @param className the class as it is written in the file of the spell or trait
     */
    public static @NotNull List<Control> of(@NotNull String kind, @Nullable String className) {
        if (className == null) return List.of();
        try {
            Controls controls = Class.forName("de.erethon.spellbook." + kind + "." + className, false, Spellbook.class.getClassLoader()).getAnnotation(Controls.class);
            return controls == null ? List.of() : Arrays.asList(controls.value());
        } catch (ClassNotFoundException | LinkageError e) {
            // Whoever loads the spell reports this already.
            return List.of();
        }
    }

    /** Adds the line below the name of the discipline, or at the top if the description begins with its text. */
    public static @NotNull List<String> add(@NotNull List<String> description, @NotNull List<Control> controls, boolean german) {
        if (controls.isEmpty() || description.isEmpty()) return description;
        List<String> lines = new ArrayList<>(description);
        boolean hasHeading = lines.size() > 1 && lines.get(1).isBlank();
        lines.add(hasHeading ? 1 : 0, "<!i>" + COLOR + text(controls, german));
        return lines;
    }

    static @NotNull String text(@NotNull List<Control> controls, boolean german) {
        return "\u25c6 " + (german ? "Kontrolle: " : "Control: ") + controls.stream().map(control -> control.label(german)).collect(Collectors.joining(", "));
    }
}
