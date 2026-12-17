package de.erethon.hecate.hint;

import de.erethon.hecate.Hecate;
import de.erethon.rhea.Rhea;
import de.erethon.rhea.RheaPrompt;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Rereading hints and switching them off. */
public final class HintDialog {

    private final Rhea rhea = new Rhea(Hecate.getInstance());
    private final HintManager manager;
    private RheaPrompt prompt;

    public HintDialog(@NotNull HintManager manager) {
        this.manager = manager;
    }

    public void open(@NotNull Player player) {
        boolean german = german(player);
        Locale locale = player.locale();
        HintProfile profile = manager.profile(player.getUniqueId());
        List<RheaPrompt.Choice> choices = new ArrayList<>();
        choices.add(new RheaPrompt.Choice(Component.text(profile.isEnabled()
                ? (german ? "Neue Tipps ausschalten" : "Turn new hints off")
                : (german ? "Neue Tipps einschalten" : "Turn new hints on"), NamedTextColor.GOLD), null, clicked -> {
            manager.setEnabled(clicked, !manager.profile(clicked.getUniqueId()).isEnabled());
            open(clicked);
        }, false));
        for (Hint hint : profile.seen()) {
            choices.add(new RheaPrompt.Choice(hint.title(locale), hint.summary(locale), clicked -> open(clicked, hint), false));
        }
        String body = profile.seen().isEmpty()
                ? (german ? "Hier sammeln sich Tipps zu allem, was du zum ersten Mal erlebst."
                        : "Hints about everything you run into for the first time are collected here.")
                : (german ? "Was möchtest du noch einmal nachlesen?" : "What would you like to read again?");
        prompt().show(player, labels(german), Component.text(german ? "Tipps" : "Hints", NamedTextColor.WHITE),
                List.of(Component.text(body, NamedTextColor.GRAY)), choices);
    }

    public void open(@NotNull Player player, @NotNull Hint hint) {
        boolean german = german(player);
        List<Component> body = new ArrayList<>();
        body.add(hint.summary(player.locale()).colorIfAbsent(NamedTextColor.WHITE));
        for (Component line : hint.details(player.locale())) {
            body.add(Component.text(" "));
            body.add(line.colorIfAbsent(NamedTextColor.GRAY));
        }
        prompt().show(player, labels(german), hint.title(player.locale()).colorIfAbsent(NamedTextColor.WHITE), body,
                List.of(new RheaPrompt.Choice(Component.text(german ? "Alle Tipps" : "All hints"), null, this::open, false)));
    }

    private RheaPrompt prompt() {
        if (prompt == null) prompt = new RheaPrompt(Hecate.getInstance(), rhea, "rhea/discipline");
        return prompt;
    }

    private static RheaPrompt.Labels labels(boolean german) {
        return new RheaPrompt.Labels(Component.text(german ? "Tipps" : "Hints"),
                Component.text(german ? "Schließen" : "Close"), Component.text(german ? "Mehr…" : "More…"));
    }

    private static boolean german(Player player) {
        return player.locale().getLanguage().equals("de");
    }
}
