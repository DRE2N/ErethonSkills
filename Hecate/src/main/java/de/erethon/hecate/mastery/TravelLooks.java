package de.erethon.hecate.mastery;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.mastery.TravelLookConfig.Kind;
import de.erethon.hecate.mastery.TravelLookConfig.Look;
import de.erethon.rhea.Rhea;
import de.erethon.rhea.RheaPrompt;
import de.erethon.spellbook.spells.vfx.PaintedParticles;
import de.erethon.spellbook.spells.vfx.PlainParticles;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Player;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Horse looks and travel trails: who owns which, which one is worn, and the window to pick them. */
public final class TravelLooks {

    /** As particles, for those who see models in their place. */
    private static final int PIECES = 10;

    private final MasteryManager manager;
    private TravelLookConfig config = TravelLookConfig.defaults();
    private Rhea rhea;
    private RheaPrompt prompt;

    public TravelLooks(@NotNull MasteryManager manager) {
        this.manager = manager;
    }

    public void apply(@NotNull TravelLookConfig config) {
        this.config = config;
    }

    public @NotNull TravelLookConfig getConfig() {
        return config;
    }

    public boolean owns(@NotNull Player player, @NotNull Look look) {
        return look.free() || manager.profile(player.getUniqueId()).looks.contains(look.id());
    }

    /** Gives a look to the account. @return false if it does not exist or is owned already */
    public boolean unlock(@NotNull Player player, @NotNull String id) {
        Look look = config.looks().get(id);
        if (look == null) {
            Hecate.log("Unknown travel look '" + id + "' for " + player.getName() + ".");
            return false;
        }
        boolean german = german(player);
        if (owns(player, look)) {
            player.sendMessage(Component.text(german ? "Diesen Look besitzt du bereits: " : "You already own this look: ", NamedTextColor.GRAY)
                    .append(Component.text(look.name().get(player.locale()), NamedTextColor.WHITE)));
            return false;
        }
        MasteryManager.Profile profile = manager.profile(player.getUniqueId());
        profile.looks.add(id);
        profile.worn.put(look.kind(), id);
        manager.save(player.getUniqueId(), profile);
        player.sendMessage(Component.text((german ? "Neuer Look: " : "New look: ") + look.name().get(player.locale()) + " (/looks)", NamedTextColor.GOLD));
        return true;
    }

    private @Nullable Look worn(Player player, Kind kind) {
        String id = manager.profile(player.getUniqueId()).worn.get(kind);
        Look look = id == null ? null : config.looks().get(id);
        return look != null && look.kind() == kind && owns(player, look) ? look : null;
    }

    String coat(Player player) {
        Look look = worn(player, Kind.HORSE);
        return (look == null ? Horse.Color.CHESTNUT : look.horseColor()).name();
    }

    /** Leaves a few particles behind the traveller, out of their own view. */
    void trail(@NotNull Player player, boolean gliding) {
        if (player.getTicksLived() % 3 != 0) return;
        Look look = worn(player, Kind.TRAIL);
        if (look == null) return;
        Location at = player.getLocation();
        var back = at.getDirection();
        if (!gliding) back.setY(0);
        if (back.lengthSquared() > 0) back.normalize().multiply(gliding ? -1.2 : -1.4);
        at.add(back).add(0, gliding ? 0.3 : -0.6, 0);
        PlainParticles.show(player, at, viewer -> {
            if (look.particle() == Particle.DUST) viewer.spawnParticle(Particle.DUST, at, 3, 0.2, 0.1, 0.2, 0, new Particle.DustOptions(look.color(), 1.1f));
            else viewer.spawnParticle(look.particle(), at, 2, 0.2, 0.1, 0.2, 0.01);
        });
        PaintedParticles.show(player, at, look.particle(), look.color(), PIECES, 0.2);
    }

    // Window

    public void open(@NotNull Player player) {
        boolean german = german(player);
        prompt().show(player, labels(german), Component.text("Looks", NamedTextColor.WHITE),
                List.of(Component.text(german ? "Aussehen für unterwegs. Es verändert nur die Optik."
                        : "Looks for the road. They are only cosmetic.", NamedTextColor.GRAY)),
                List.of(kindButton(player, Kind.HORSE, german ? "Reittier" : "Mount"),
                        kindButton(player, Kind.TRAIL, german ? "Spur beim Gleiten und Reiten" : "Trail while gliding and riding")));
    }

    private RheaPrompt.Choice kindButton(Player player, Kind kind, String label) {
        Look worn = worn(player, kind);
        String current = worn == null ? "Standard" : worn.name().get(player.locale());
        return new RheaPrompt.Choice(Component.text(label, NamedTextColor.WHITE).append(Component.text(" – " + current, NamedTextColor.GRAY)),
                null, clicked -> openKind(clicked, kind), false);
    }

    private void openKind(Player player, Kind kind) {
        boolean german = german(player);
        Look worn = worn(player, kind);
        List<RheaPrompt.Choice> choices = new ArrayList<>();
        choices.add(new RheaPrompt.Choice(Component.text("Standard", worn == null ? NamedTextColor.GREEN : NamedTextColor.WHITE),
                null, clicked -> wear(clicked, kind, null), false));
        for (Look look : config.looks().values()) {
            if (look.kind() != kind) continue;
            boolean owned = owns(player, look);
            choices.add(new RheaPrompt.Choice(Component.text(look.name().get(player.locale()),
                    look == worn ? NamedTextColor.GREEN : owned ? NamedTextColor.WHITE : NamedTextColor.DARK_GRAY),
                    owned ? null : Component.text(german ? "Noch nicht freigeschaltet" : "Not unlocked yet"),
                    owned ? clicked -> wear(clicked, kind, look) : null, false));
        }
        prompt().show(player, labels(german), Component.text(kind == Kind.HORSE ? (german ? "Reittier" : "Mount")
                : (german ? "Spur" : "Trail"), NamedTextColor.WHITE),
                List.of(Component.text(german ? "Weitere Looks gibt es in der Chronik und durch Quests."
                        : "The chronicle and quests offer more looks.", NamedTextColor.GRAY)), choices);
    }

    private void wear(Player player, Kind kind, @Nullable Look look) {
        MasteryManager.Profile profile = manager.profile(player.getUniqueId());
        if (look == null) {
            profile.worn.remove(kind);
        } else if (owns(player, look)) {
            profile.worn.put(kind, look.id());
        }
        manager.save(player.getUniqueId(), profile);
        openKind(player, kind);
    }

    private RheaPrompt prompt() {
        if (prompt == null) {
            rhea = new Rhea(Hecate.getInstance());
            prompt = new RheaPrompt(Hecate.getInstance(), rhea, "rhea/discipline");
        }
        return prompt;
    }

    private static RheaPrompt.Labels labels(boolean german) {
        return new RheaPrompt.Labels(Component.text("Looks"), Component.text(german ? "Schließen" : "Close"),
                Component.text(german ? "Mehr…" : "More…"));
    }

    private static boolean german(Player player) {
        return player.locale().getLanguage().equals("de");
    }
}
