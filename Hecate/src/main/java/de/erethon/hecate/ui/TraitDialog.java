package de.erethon.hecate.ui;

import de.erethon.spellbook.combat.Control;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.classes.Traitline;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.progression.LevelUtil;
import de.erethon.hecate.trait.TraitManager;
import de.erethon.hecate.trait.TraitProfile;
import de.erethon.hecate.trait.TraitSlot;
import de.erethon.hecate.trait.TrialConfig;
import de.erethon.rhea.Rhea;
import de.erethon.rhea.RheaPrompt;
import de.erethon.rhea.RheaTemplate;
import de.erethon.spellbook.api.TraitData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The trait window: one tab per slot with its three options, and the trials that unlock them. */
public final class TraitDialog {

    private static final int OPTIONS = 3;
    private static final TextColor COST = TextColor.color(0xD9A883);

    private final Hecate plugin;
    private final TraitManager manager;
    private final Rhea rhea;
    private final RheaPrompt prompt;
    private final Map<String, RheaTemplate> templates = new HashMap<>();

    public TraitDialog(@NotNull Hecate plugin, @NotNull TraitManager manager) {
        this.plugin = plugin;
        this.manager = manager;
        rhea = new Rhea(plugin);
        prompt = new RheaPrompt(plugin, rhea, "rhea/discipline");
        for (String language : List.of("en", "de")) for (TraitSlot slot : TraitSlot.values()) {
            String id = "trait-" + language + "-" + slot.ordinal();
            try {
                templates.put(id, RheaTemplate.read(plugin, "rhea/discipline/" + id + ".json"));
            } catch (Exception ex) {
                throw new IllegalStateException("Missing trait dialog template " + id, ex);
            }
        }
    }

    public void open(@NotNull Player player) {
        open(player, TraitSlot.STYLE, null);
    }

    private void open(Player player, TraitSlot slot, @Nullable Component notice) {
        boolean german = german(player);
        HCharacter character = plugin.getDatabaseManager().getCurrentCharacter(player);
        Traitline discipline = character == null ? null : character.getTraitline();
        if (discipline == null || discipline.getTraitSlots().isEmpty()) {
            player.closeDialog();
            player.sendMessage(Component.text(discipline == null
                    ? (german ? "Wähle zuerst eine Disziplin." : "Choose a discipline first.")
                    : (german ? "Diese Disziplin hat noch keine Merkmale." : "This discipline has no traits yet."), NamedTextColor.RED));
            return;
        }
        LevelUtil.getCharacterLevel(character).whenComplete((level, failure) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline() || plugin.getDatabaseManager().getCurrentCharacter(player) != character
                            || character.getTraitline() != discipline) return;
                    if (failure != null || level == null) {
                        player.sendMessage(Component.text(german ? "Deine Stufe konnte nicht geladen werden."
                                : "Could not load your character level.", NamedTextColor.RED));
                        return;
                    }
                    show(player, character, discipline, slot, Math.max(1, level), notice);
                }));
    }

    private void show(Player player, HCharacter character, Traitline discipline, TraitSlot slot, int level,
                      @Nullable Component notice) {
        boolean german = german(player);
        boolean scaledPvP = manager.isScaledPvP(character);
        TraitProfile profile = manager.profile(player.getUniqueId());
        int available = profile.available(discipline.getId());
        Rhea.DialogBuilder dialog = rhea.dialog(templates.get("trait-" + (german ? "de" : "en") + "-" + slot.ordinal()),
                Component.text(german ? "Merkmale" : "Traits"), Component.text(german ? "Schließen" : "Close"));

        dialog.slot("summary", notice != null ? notice : summary(disciplineName(discipline, german), available, scaledPvP, german));
        for (TraitSlot tab : TraitSlot.values()) {
            Traitline.SlotOptions options = discipline.getTraitSlots().get(tab);
            boolean open = manager.isOpen(character, discipline, tab, level);
            TraitData chosen = manager.chosen(player.getUniqueId(), character, discipline, tab);
            String status = options == null ? "—" : open && chosen != null ? name(chosen, german)
                    : (german ? "Ab Stufe " : "From level ") + options.level();
            dialog.slot("slot-name:" + tab.ordinal(), Component.text(tab.label(german), DisciplineText.LIGHT));
            dialog.slot("slot-status:" + tab.ordinal(), Component.text(status, open ? DisciplineText.GOLD : DisciplineText.LOCKED));
            dialog.action("slot:" + tab.ordinal(), clicked -> open(clicked, tab, null));
            dialog.hover("slot:" + tab.ordinal(), Component.text(tab.label(german), DisciplineText.GOLD)
                    .append(Component.newline()).append(Component.text(explain(tab, german), DisciplineText.MUTED)));
        }

        Traitline.SlotOptions options = discipline.getTraitSlots().get(slot);
        for (int index = 0; index < OPTIONS; index++) {
            TraitData trait = options != null && index < options.traits().size() ? options.traits().get(index) : null;
            if (trait == null) {
                dialog.slot("option-name:" + index, Component.text("—", DisciplineText.LOCKED));
                dialog.slot("option-state:" + index, Component.empty());
                dialog.slot("option-text:" + index, Component.empty());
                continue;
            }
            option(dialog, player, character, discipline, slot, options, trait, index, level, available);
        }
        trials(dialog, profile, discipline, german);
        dialog.route("traits", clicked -> open(clicked, slot, null)).show(player);
    }

    private void option(Rhea.DialogBuilder dialog, Player player, HCharacter character, Traitline discipline, TraitSlot slot,
                        Traitline.SlotOptions options, TraitData trait, int index, int level, int available) {
        boolean german = german(player);
        boolean open = manager.isOpen(character, discipline, slot, level);
        boolean usable = manager.isScaledPvP(character)
                || manager.profile(player.getUniqueId()).isUnlocked(discipline.getId(), options.ids(), trait.getId());
        boolean used = open && trait.equals(manager.chosen(player.getUniqueId(), character, discipline, slot));
        String state = !open ? (german ? "Ab Stufe " : "From level ") + options.level()
                : used ? (german ? "Aktiv" : "In use")
                : usable ? (german ? "Auswählen" : "Use")
                : available > 0 ? (german ? "Freischalten" : "Unlock")
                : (german ? "Braucht eine Prüfung" : "Needs a trial");
        dialog.slot("option-name:" + index, Component.text(name(trait, german), used ? DisciplineText.GOLD : DisciplineText.LIGHT));
        dialog.slot("option-state:" + index, Component.text(state, used || open && (usable || available > 0)
                ? DisciplineText.GOLD : DisciplineText.LOCKED));
        Component text = description(trait, german);
        dialog.slot("option-text:" + index, text);
        dialog.hover("option:" + index, Component.text(name(trait, german), DisciplineText.GOLD)
                .append(Component.newline()).append(text)
                .append(Component.newline()).append(Component.text(state, DisciplineText.MUTED)));
        if (!open || used) return;
        if (usable) {
            dialog.action("option:" + index, clicked -> choose(clicked, slot, trait));
        } else if (available > 0) {
            dialog.action("option:" + index, clicked -> confirm(clicked, discipline, slot, trait));
        }
    }

    private void trials(Rhea.DialogBuilder dialog, TraitProfile profile, Traitline discipline, boolean german) {
        List<TrialConfig.Trial> trials = List.copyOf(manager.getConfig().trials().values());
        int passed = 0;
        for (int index = 0; index < TrialConfig.MAX_TRIALS; index++) {
            if (index >= trials.size()) {
                dialog.slot("trial-name:" + index, Component.empty());
                continue;
            }
            TrialConfig.Trial trial = trials.get(index);
            boolean done = profile.hasCompleted(discipline.getId(), trial.id());
            if (done) passed++;
            dialog.slot("trial-name:" + index, Component.text(trial.name(german), done ? DisciplineText.GOLD : DisciplineText.LOCKED));
            dialog.hover("trial:" + index, Component.text(trial.name(german), DisciplineText.GOLD)
                    .append(Component.newline()).append(Component.text(trial.hint(german), DisciplineText.LIGHT))
                    .append(Component.newline()).append(Component.text(done ? (german ? "Bestanden" : "Passed")
                            : (german ? "Noch offen" : "Not passed yet"), DisciplineText.MUTED)));
        }
        dialog.slot("trial-count", Component.text(german ? passed + " von " + trials.size() + " bestanden"
                : passed + " of " + trials.size() + " passed", DisciplineText.MUTED));
    }

    private void choose(Player player, TraitSlot slot, TraitData trait) {
        HCharacter character = plugin.getDatabaseManager().getCurrentCharacter(player);
        if (character == null || character.getTraitline() == null) {
            player.closeDialog();
            return;
        }
        boolean german = german(player);
        TraitManager.Result result = manager.choose(player, character, character.getTraitline(), slot, trait.getId(), character.getLevel());
        open(player, slot, switch (result) {
            case DONE -> null;
            case IN_COMBAT -> Component.text(german ? "Verlasse den Kampfmodus, um Merkmale zu wechseln."
                    : "Leave combat mode to change traits.", COST);
            case SLOT_CLOSED, LOCKED -> Component.text(german ? "Dieses Merkmal ist noch gesperrt."
                    : "This trait is still locked.", COST);
        });
    }

    private void confirm(Player player, Traitline discipline, TraitSlot slot, TraitData trait) {
        boolean german = german(player);
        prompt.confirm(player, new RheaPrompt.Labels(Component.text(german ? "Merkmale" : "Traits"),
                        Component.text(german ? "Schließen" : "Close"), Component.text(german ? "Mehr…" : "More…")),
                Component.text(name(trait, german), NamedTextColor.WHITE),
                List.of(description(trait, german), Component.text(" "), Component.text(german
                        ? "Eine bestandene Prüfung einsetzen? Das Merkmal bleibt für alle deine Charaktere mit dieser Disziplin frei."
                        : "Spend one passed trial? The trait stays unlocked for all your characters with this discipline.", NamedTextColor.GRAY)),
                new RheaPrompt.Choice(Component.text(german ? "Freischalten" : "Unlock", NamedTextColor.GOLD), null, clicked -> {
                    if (manager.unlock(clicked, discipline, slot, trait.getId())) {
                        choose(clicked, slot, trait);
                    } else {
                        open(clicked, slot, null);
                    }
                }, false),
                new RheaPrompt.Choice(Component.text(german ? "Zurück" : "Back"), null, clicked -> open(clicked, slot, null), false));
    }

    private static Component summary(String discipline, int available, boolean scaledPvP, boolean german) {
        String text;
        if (scaledPvP) {
            text = german ? "Hier kämpfen alle gleich: Alle Merkmale sind frei." : "Everyone fights as equals here: all traits are open.";
        } else if (available > 0) {
            text = german ? (available == 1 ? "Du kannst 1 Merkmal freischalten." : "Du kannst " + available + " Merkmale freischalten.")
                    : (available == 1 ? "You can unlock 1 trait." : "You can unlock " + available + " traits.");
        } else {
            text = german ? "Prüfungen schalten weitere Merkmale frei." : "Pass trials to unlock more traits.";
        }
        return Component.text(discipline, DisciplineText.GOLD).append(Component.newline())
                .append(Component.text(text, DisciplineText.MUTED));
    }

    private static String explain(TraitSlot slot, boolean german) {
        return switch (slot) {
            case STYLE -> german ? "Verändert eine deiner Fähigkeiten." : "Changes one of your skills.";
            case FOOTWORK -> german ? "Verändert, wie du ausweichst und dich bewegst." : "Changes how you dodge and move.";
            case BOND -> german ? "Verändert, was du im Kampf für andere tust." : "Changes what you do for others in a fight.";
        };
    }

    /** First line is what the trait does, the rest what it costs. How it controls enemies stands above. */
    private static Component description(TraitData trait, boolean german) {
        List<String> lines = trait.getStringList("description." + (german ? "de" : "en"));
        if (lines.isEmpty()) lines = trait.getStringList("description.en");
        Component result = Component.empty();
        List<Control> controls = ControlLine.of("traits", trait.getString("class"));
        if (!controls.isEmpty()) {
            result = result.append(Component.text(ControlLine.text(controls, german), TextColor.color(0x6EC8FF))).append(Component.newline());
        }
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) result = result.append(Component.newline());
            result = result.append(Component.text(DisciplineText.plain(lines.get(i)), i == 0 ? DisciplineText.LIGHT : COST));
        }
        return result;
    }

    private static String name(TraitData trait, boolean german) {
        String name = DisciplineText.plain(trait.getString("name." + (german ? "de" : "en"), trait.getString("name.en")));
        return name.isEmpty() ? trait.getId() : name;
    }

    private static String disciplineName(Traitline discipline, boolean german) {
        String name = DisciplineText.plain(discipline.getString("displayName." + (german ? "de" : "en")));
        return name.isEmpty() ? discipline.getId() : name;
    }

    private static boolean german(Player player) {
        return player.locale().getLanguage().equals("de");
    }
}
