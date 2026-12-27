package de.erethon.hecate.mastery;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import de.erethon.hecate.Hecate;
import de.erethon.rhea.Rhea;
import de.erethon.rhea.RheaPrompt;
import de.erethon.rhea.RheaTemplate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** The mastery overview: points per track, unlockable masteries and the mount button. */
public final class MasteryDialog {

    /** Lines of masteries the window has room for. */
    private static final int LINES = 5;

    private final Rhea rhea = new Rhea(Hecate.getInstance());
    private final java.util.Map<String, RheaTemplate> pages = new java.util.HashMap<>();
    private final MasteryManager manager;
    private final MasteryListener listener;
    private RheaPrompt prompt;

    public MasteryDialog(@NotNull MasteryManager manager, @NotNull MasteryListener listener) {
        this.manager = manager;
        this.listener = listener;
        for (String locale : List.of("de", "en")) {
            for (int i = 0; i < LINES; i++) {
                String key = "mastery-" + locale + "-" + i;
                try {
                    pages.put(key, RheaTemplate.read(Hecate.getInstance(), "rhea/discipline/" + key + ".json"));
                } catch (Exception ex) {
                    Hecate.log("Mastery window unavailable: " + ex.getMessage());
                    return;
                }
            }
        }
    }

    public void open(@NotNull Player player) {
        open(player, 0);
    }

    private void open(Player player, int selected) {
        var config = manager.getConfig();
        var visible = config.masteries().values().stream().filter(m -> !m.hidden() && MountTraining.owner(m) == null).toList();
        var roots = visible.stream().filter(m -> m.requires().isEmpty()).toList();
        // Keep custom trees and additional tracks accessible via the full list.
        if (!config.enabled() || roots.size() != LINES || config.tracks().size() != 1 || pages.size() != 2 * LINES) {
            openList(player);
            return;
        }
        List<List<MasteryConfig.Mastery>> lines = new ArrayList<>();
        for (var root : roots) {
            List<MasteryConfig.Mastery> line = new ArrayList<>();
            line.add(root);
            while (line.size() < 6) {
                String parent = line.getLast().id();
                var next = visible.stream().filter(m -> m.requires().equals(List.of(parent))).toList();
                if (next.size() != 1) break;
                line.add(next.getFirst());
            }
            lines.add(line);
        }
        if (lines.stream().mapToInt(List::size).sum() != visible.size()) {
            openList(player);
            return;
        }
        boolean de = german(player);
        var profile = manager.profile(player.getUniqueId());
        var locale = player.locale();
        var dialog = rhea.dialog(pages.get("mastery-" + (de ? "de" : "en") + "-" + selected),
                Component.text(de ? "Meisterschaften" : "Masteries"), Component.text(de ? "Schließen" : "Close"));
        dialog.slot("mounts-label", Component.text(de ? "Reittiere" : "Mounts", NamedTextColor.WHITE));
        dialog.action("mounts", this::stable);
        String track = config.defaultTrack();
        dialog.slot("player-state", Component.text(manager.availablePoints(profile, track)
                + (de ? " Punkte frei · Fundorte" : " points free · Where to find"), NamedTextColor.GOLD));
        dialog.action("places", this::places);
        for (int i = 0; i < lines.size(); i++) {
            int index = i;
            var path = lines.get(i);
            long count = path.stream().filter(m -> profile.has(m.id())).count();
            dialog.slot("name:" + i, Component.text(roots.get(i).name().get(locale), NamedTextColor.WHITE));
            dialog.slot("status:" + i, Component.text(count + "/" + path.size(), NamedTextColor.GOLD));
            dialog.action("discipline:" + i, clicked -> open(clicked, index));
        }
        var line = lines.get(selected);
        var root = line.getFirst();
        var next = line.stream().filter(m -> !profile.has(m.id())).findFirst().orElse(null);
        dialog.slot("detail-title", Component.text(root.name().get(locale), NamedTextColor.GOLD));
        dialog.slot("detail-description", Component.text(next == null
                ? (de ? "Alle Stufen gemeistert." : "All steps mastered.") : next.description().get(locale), NamedTextColor.WHITE));
        for (int i = 0; i < 6; i++) {
            if (i >= line.size()) {
                dialog.slot("ability-name:" + i, Component.empty());
                continue;
            }
            var step = line.get(i);
            boolean owned = profile.has(step.id());
            dialog.slot("ability-name:" + i, Component.text((owned ? "+ " : step.cost() + " P · ") + step.name().get(locale),
                    owned ? NamedTextColor.GREEN : step == next ? NamedTextColor.GOLD : NamedTextColor.WHITE));
            dialog.hover("ability:" + i, tooltip(player, step, ""));
            if (step == next && manager.canUnlock(player, step.id()) == MasteryManager.UnlockResult.OK) {
                dialog.action("ability:" + i, clicked -> confirm(clicked, step));
            }
        }
        boolean ride = root.effect() == MasteryConfig.Effect.MOUNT && profile.has(root.id());
        boolean buy = next != null && manager.canUnlock(player, next.id()) == MasteryManager.UnlockResult.OK;
        dialog.slot("equip-status", Component.text(next == null ? (de ? "Gemeistert" : "Mastered")
                : next.cost() + (de ? " P · Stufe anklicken" : " P · Click next step"), NamedTextColor.WHITE));
        String label = ride ? (de ? "Reittiere" : "Mounts") : buy ? (de ? "Freischalten" : "Unlock")
                : next == null ? (de ? "Fertig" : "Complete") : (de ? "Punkte fehlen" : "Need points");
        dialog.slot("equip-label", Component.text(label, NamedTextColor.WHITE));
        if (ride) dialog.action("equip", this::stable);
        else if (buy) dialog.action("equip", clicked -> confirm(clicked, next));
        dialog.route("masteries", clicked -> open(clicked, selected)).show(player);
    }

    private void openList(Player player) {
        boolean german = german(player);
        Locale locale = player.locale();
        MasteryConfig config = manager.getConfig();
        if (!config.enabled()) {
            player.sendMessage(Component.text(german ? "Meisterschaften sind derzeit deaktiviert." : "Masteries are currently disabled.", NamedTextColor.RED));
            return;
        }
        MasteryManager.Profile profile = manager.profile(player.getUniqueId());
        List<Component> body = new ArrayList<>();
        boolean single = config.tracks().size() == 1;
        body.add(Component.text(german ? "Punkte gibt es für Orte, Quests, Dungeons und Herausforderungen."
                : "Points come from places, quests, dungeons and challenges.", NamedTextColor.GRAY));
        MasteryConfig.Track here = config.trackForWorld(player.getWorld().getName());
        for (MasteryConfig.Track track : config.tracks().values()) {
            String points = manager.availablePoints(profile, track.id()) + (german ? " Meisterschaftspunkte frei" : " mastery points free");
            Component line = single ? Component.text(points, NamedTextColor.WHITE)
                    : Component.text(track.name().get(locale), here == track ? NamedTextColor.GOLD : NamedTextColor.WHITE)
                    .append(Component.text(" · " + points, NamedTextColor.GRAY));
            body.add(line);
        }

        List<RheaPrompt.Choice> buttons = new ArrayList<>();
        buttons.add(button(Component.text(german ? "Fundorte" : "Where to find points", NamedTextColor.AQUA), null, this::places));
        buttons.add(button(Component.text(german ? "Reittiere" : "Mounts", NamedTextColor.AQUA), null, this::stable));
        for (MasteryConfig.Mastery mastery : config.masteries().values()) {
            if (MountTraining.owner(mastery) != null || mastery.hidden() && !profile.has(mastery.id())) {
                continue;
            }
            MasteryManager.UnlockResult state = manager.canUnlock(player, mastery.id());
            MasteryConfig.Track track = config.tracks().get(mastery.track());
            String trackName = single ? "" : track == null ? mastery.track() : track.name().get(locale);
            NamedTextColor color = switch (state) {
                case ALREADY -> NamedTextColor.GREEN;
                case OK -> NamedTextColor.GOLD;
                default -> NamedTextColor.DARK_GRAY;
            };
            String status = switch (state) {
                case ALREADY -> german ? "gemeistert" : "mastered";
                case OK -> (german ? "freischalten: " : "unlock: ") + mastery.cost() + " P";
                case MISSING_REQUIREMENT -> german ? "Voraussetzung fehlt" : "requirement missing";
                default -> (mastery.cost() + " P " + trackName).trim();
            };
            Component label = Component.text(mastery.name().get(locale), color)
                    .append(Component.text(" – " + status, NamedTextColor.GRAY));
            Component tooltip = tooltip(player, mastery, trackName);
            buttons.add(button(label, tooltip, state == MasteryManager.UnlockResult.OK
                    ? clicked -> confirm(clicked, mastery) : null));
        }
        prompt().show(player, labels(german), Component.text(german ? "Meisterschaften" : "Masteries", NamedTextColor.WHITE), body, buttons);
    }

    /** Where points are left, places with open points first. */
    private void places(Player player) {
        boolean de = german(player);
        var profile = manager.profile(player.getUniqueId());
        List<Component> body = new ArrayList<>();
        manager.getConfig().places().values().stream()
                .filter(place -> !place.sources().isEmpty())
                .sorted(java.util.Comparator.comparing(place -> manager.found(profile, place) == place.sources().size()))
                .forEach(place -> {
                    int found = manager.found(profile, place);
                    int all = place.sources().size();
                    body.add(Component.text(place.name().get(player.locale()) + ": " + found + (de ? " von " : " of ") + all,
                            found == all ? NamedTextColor.GREEN : NamedTextColor.WHITE));
                });
        if (body.isEmpty()) {
            body.add(Component.text(de ? "Noch keine Fundorte" : "No places yet", NamedTextColor.GRAY));
        }
        prompt().show(player, labels(de), Component.text(de ? "Meisterschaftspunkte" : "Mastery points"), body, List.of(), this::places);
    }

    public void call(Player player, String id) {
        for (Steed steed : Steed.values()) {
            if (steed.name().equalsIgnoreCase(id) || steed.en.replace(" ", "").equalsIgnoreCase(id)
                    || steed.de.equalsIgnoreCase(id)) {
                call(player, steed);
                return;
            }
        }
        stable(player);
    }

    private void call(Player player, Steed steed) {
        Component reason = listener.summonMount(player, steed);
        if (reason != null) player.sendMessage(reason.color(NamedTextColor.RED));
        else player.sendActionBar(Component.text(german(player) ? steed.hintDe : steed.hintEn, NamedTextColor.AQUA));
    }

    public void stable(Player player) {
        boolean de = german(player);
        List<RheaPrompt.Choice> choices = new ArrayList<>();
        List<Component> goals = new ArrayList<>();
        if (!manager.hasEffect(player, MasteryConfig.Effect.MOUNT)) {
            goals.add(Component.text(de ? "Schalte zuerst Reiten unter /mastery frei."
                    : "Unlock Riding in /mastery to call your first mounts.", NamedTextColor.GOLD));
        }
        goals.add(Component.text(de ? "Verbessere Reittiere mit Meisterschaftspunkten. Farben über /looks."
                : "Spend mastery points on mount upgrades. Change coats in /looks."));
        for (Steed steed : Steed.values()) {
            boolean done = manager.profile(player.getUniqueId()).claims.contains(RidingChallenge.key(steed));
            goals.add(Component.text((done ? "+ " : "") + (de ? steed.de : steed.en) + " · "
                    + RidingChallenge.goal(steed, de), done ? NamedTextColor.GREEN : NamedTextColor.AQUA));
            boolean ready = manager.hasEffect(player, steed.unlock) && manager.hasEffect(player, MasteryConfig.Effect.MOUNT);
            String needed = manager.getConfig().masteries().values().stream()
                    .filter(m -> m.effect() == steed.unlock).map(m -> m.name().get(player.locale()))
                    .findFirst().orElse("—");
            String title = (de ? steed.de : steed.en) + " · " + (ready
                    ? manager.training.rank(manager.profile(player.getUniqueId()), steed) + "/2" : needed);
            choices.add(new RheaPrompt.Choice(Component.text(title, ready ? NamedTextColor.GOLD : NamedTextColor.GRAY),
                    Component.text(de ? steed.hintDe : steed.hintEn).append(Component.newline())
                            .append(Component.text("/mount " + steed.name().toLowerCase(Locale.ROOT), NamedTextColor.GRAY)),
                    clicked -> training(clicked, steed), false));
        }
        prompt().show(player, labels(de), Component.text(de ? "Reittiere" : "Mounts"),
                goals, choices, this::stable);
    }

    private void training(Player player, Steed type) {
        boolean de = german(player);
        var profile = manager.profile(player.getUniqueId());
        List<Component> details = new ArrayList<>();
        List<RheaPrompt.Choice> choices = new ArrayList<>();
        details.add(Component.text(de ? type.hintDe : type.hintEn));
        boolean ready = manager.hasEffect(player, type.unlock) && manager.hasEffect(player, MasteryConfig.Effect.MOUNT);
        choices.add(new RheaPrompt.Choice(Component.text(ready ? (de ? "Rufen" : "Summon")
                : (de ? "Reitmeisterschaften" : "Riding masteries"), NamedTextColor.GOLD), null,
                ready ? clicked -> call(clicked, type) : clicked -> {
                    var mastery = manager.getConfig().masteries().values().stream()
                            .filter(step -> step.effect() == type.unlock).findFirst();
                    if (mastery.isPresent()) reopen(clicked, mastery.get());
                    else open(clicked);
                }, ready));
        var config = manager.getConfig();
        String shownTrack = null;
        for (int i = 1; i <= 2; i++) {
            var step = manager.training.step(type, i);
            if (step == null || step.hidden() && !profile.has(step.id())) continue;
            if (!step.track().equals(shownTrack)) {
                shownTrack = step.track();
                details.add(Component.text(manager.availablePoints(profile, shownTrack)
                        + (de ? " Punkte frei" : " points free"), NamedTextColor.GOLD));
            }
            var state = manager.canUnlock(player, step.id());
            boolean learned = state == MasteryManager.UnlockResult.ALREADY;
            boolean buy = state == MasteryManager.UnlockResult.OK;
            String numeral = i == 1 ? "I" : "II";
            details.add(Component.text(numeral + " · " + step.description().get(player.locale()),
                    learned ? NamedTextColor.GREEN : NamedTextColor.WHITE));
            String status = learned ? (de ? "Gemeistert" : "Mastered")
                    : state == MasteryManager.UnlockResult.MISSING_REQUIREMENT ? (de ? "Gesperrt" : "Locked")
                    : price(step.cost(), de);
            choices.add(button(Component.text(numeral + " · " + step.name().get(player.locale()) + " · " + status,
                    learned ? NamedTextColor.GREEN : buy ? NamedTextColor.GOLD : NamedTextColor.GRAY),
                    tooltip(player, step, ""), buy ? clicked -> confirm(clicked, step) : null));
        }
        boolean done = profile.claims.contains(RidingChallenge.key(type));
        details.add(Component.text((done ? (de ? "Geschafft" : "Complete") : (de ? "+1 Punkt" : "+1 point"))
                + " · " + RidingChallenge.goal(type, de), done ? NamedTextColor.GREEN : NamedTextColor.AQUA));
        prompt().show(player, labels(de), Component.text(de ? type.de : type.en), details, choices,
                clicked -> training(clicked, type));
    }

    private Component tooltip(Player player, MasteryConfig.Mastery mastery, String trackName) {
        boolean german = german(player);
        Component tooltip = Component.text(mastery.name().get(player.locale()), NamedTextColor.GOLD);
        String description = mastery.description().get(player.locale());
        if (!description.isBlank()) {
            tooltip = tooltip.append(Component.newline()).append(Component.text(description, NamedTextColor.WHITE));
        }
        tooltip = tooltip.append(Component.newline()).append(Component.text((trackName.isEmpty() ? "" : trackName + " · ") + price(mastery.cost(), german), NamedTextColor.GRAY));
        if (!mastery.requires().isEmpty()) {
            List<String> names = new ArrayList<>();
            for (String required : mastery.requires()) {
                MasteryConfig.Mastery other = manager.getConfig().masteries().get(required);
                names.add(other == null ? required : other.name().get(player.locale()));
            }
            tooltip = tooltip.append(Component.newline()).append(Component.text(
                    (german ? "Benötigt: " : "Requires: ") + String.join(", ", names), NamedTextColor.GRAY));
        }
        return tooltip;
    }

    private static String price(int points, boolean german) {
        if (points == 1) return german ? "1 Meisterschaftspunkt" : "1 mastery point";
        return points + (german ? " Meisterschaftspunkte" : " mastery points");
    }

    private void confirm(Player player, MasteryConfig.Mastery mastery) {
        boolean german = german(player);
        prompt().confirm(player, labels(german), Component.text(mastery.name().get(player.locale()), NamedTextColor.WHITE),
                List.of(Component.text(mastery.description().get(player.locale()), NamedTextColor.WHITE), Component.text(" "),
                        Component.text(german
                                ? price(mastery.cost(), true) + " ausgeben, um diese Meisterschaft dauerhaft für alle deine Charaktere freizuschalten?"
                                : "Spend " + price(mastery.cost(), false) + " to unlock this mastery for all your characters?", NamedTextColor.GRAY)),
                button(Component.text(german ? "Freischalten" : "Unlock", NamedTextColor.GOLD), null, clicked -> {
                    MasteryManager.UnlockResult result = manager.unlock(clicked, mastery.id());
                    if (result == MasteryManager.UnlockResult.OK) {
                        clicked.sendMessage(Component.text((german ? "Gemeistert: " : "Mastered: ")
                                + mastery.name().get(clicked.locale()), NamedTextColor.GOLD));
                    }
                    reopen(clicked, mastery);
                }),
                button(Component.text(german ? "Zurück" : "Back"), null, clicked -> reopen(clicked, mastery)));
    }

    /** Returns to the line the mastery belongs to. */
    private void reopen(Player player, MasteryConfig.Mastery mastery) {
        Steed companion = MountTraining.owner(mastery);
        if (companion != null) {
            training(player, companion);
            return;
        }
        var masteries = manager.getConfig().masteries();
        var root = mastery;
        for (int i = 0; i < masteries.size() && !root.requires().isEmpty(); i++) {
            var parent = masteries.get(root.requires().getFirst());
            if (parent == null) break;
            root = parent;
        }
        var roots = masteries.values().stream().filter(m -> !m.hidden() && MountTraining.owner(m) == null && m.requires().isEmpty()).toList();
        open(player, Math.max(0, roots.indexOf(root)));
    }

    private RheaPrompt prompt() {
        if (prompt == null) prompt = new RheaPrompt(Hecate.getInstance(), rhea, "rhea/discipline");
        return prompt;
    }

    private static RheaPrompt.Labels labels(boolean german) {
        return new RheaPrompt.Labels(Component.text(german ? "Meisterschaften" : "Masteries"),
                Component.text(german ? "Schließen" : "Close"), Component.text(german ? "Mehr…" : "More…"));
    }

    private static RheaPrompt.Choice button(Component label, Component tooltip, Consumer<Player> action) {
        return new RheaPrompt.Choice(label, tooltip, action, false);
    }

    private static boolean german(Player player) {
        return player.locale().getLanguage().equals("de");
    }
}
