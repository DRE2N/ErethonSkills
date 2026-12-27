package de.erethon.hecate.ui;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.charselection.SelectionText;
import de.erethon.hecate.classes.HClass;
import de.erethon.rhea.Rhea;
import de.erethon.rhea.RheaTemplate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.translation.GlobalTranslator;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Pictures and a short text for each class, shown before a new character takes it. */
public final class ClassDialog {

    /** The classes with pictures in class.html. */
    private static final List<String> PICTURED = List.of("warrior", "paladin", "warlock");

    private final Rhea rhea;
    private final Map<String, RheaTemplate> templates = new HashMap<>();

    public ClassDialog(Hecate plugin) {
        this.rhea = new Rhea(plugin);
        for (String id : PICTURED) {
            try {
                templates.put(id, RheaTemplate.read(plugin, "rhea/discipline/class-" + id + ".json"));
            } catch (Exception ex) {
                throw new IllegalStateException("Missing class dialog template " + id, ex);
            }
        }
    }

    public boolean hasPictures(HClass hClass) {
        return templates.containsKey(key(hClass));
    }

    /** @param choose runs once the player has decided on the class */
    public void open(Player player, HClass hClass, Runnable choose) {
        Component name = text(player, hClass.getDisplayName(), DisciplineText.LIGHT);
        Component label = text(player, Component.translatable("hecate.character.lobby.choose"), DisciplineText.LIGHT);
        rhea.dialog(templates.get(key(hClass)), name, text(player, Component.translatable("hecate.character.lobby.back"), DisciplineText.LIGHT))
                .slot("title", name)
                .slot("gear", text(player, SelectionText.gear(hClass.getStarterTraitline()), DisciplineText.MUTED))
                .slot("description", text(player, hClass.getDescription(), DisciplineText.LIGHT))
                .slot("choose-label", label)
                .action("choose", clicked -> {
                    clicked.closeDialog();
                    choose.run();
                })
                .hover("choose", name)
                .route("class", clicked -> open(clicked, hClass, choose))
                .show(player);
    }

    // Windows measure their text, so it has to be translated before
    private static Component text(Player player, Component text, TextColor color) {
        return GlobalTranslator.render(text, player.locale()).colorIfAbsent(color);
    }

    private static String key(HClass hClass) {
        return hClass.getId().toLowerCase(Locale.ROOT);
    }
}
