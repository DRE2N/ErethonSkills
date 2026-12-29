package de.erethon.hecate.ui;

import de.erethon.spellbook.spells.vfx.SkillVfx;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Says at the top of the screen what is about to happen in a fight, above a needle whose fill draws together towards an
 * eye until it does. Players without the resource pack see an ordinary boss bar.
 */
public final class OmenBar {

    public enum Mood {
        /** Whoever does nothing about it dies. Goes with ground full of skulls. */
        DEADLY(0xD9A8FF, '\ue380', '\ue367', BossBar.Color.PURPLE),
        /** Something bad comes. */
        DANGER(0xF59A8E, '\ue368', '\ue364', BossBar.Color.RED),
        /** The players can do something about it right now. */
        CHANCE(0xAEE3FF, '\ue370', '\ue365', BossBar.Color.BLUE),
        /** They did. */
        DONE(0xFFE09A, '\ue378', '\ue366', BossBar.Color.YELLOW);

        private final TextColor text;
        private final char fill;
        private final char eye;
        private final BossBar.Color plain;

        Mood(int text, char fill, char eye, BossBar.Color plain) {
            this.text = TextColor.color(text);
            this.fill = fill;
            this.eye = eye;
            this.plain = plain;
        }
    }

    private static final Key NAME_FONT = Key.key("hecate", "cast_name");
    // Geometry from tools/boss_bars.py
    private static final String FRAME = "\ue360\ue361\ue362\ue363";
    static final int FRAME_WIDTH = 160;
    static final int FILL_WIDTH = 132;
    private static final int EYE_WIDTH = 16;

    // The pack hides the strip of purple bars.
    private final BossBar line = BossBar.bossBar(Component.empty(), 0, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
    private final BossBar needle = BossBar.bossBar(Component.empty(), 0, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
    private final BossBar plain = BossBar.bossBar(Component.empty(), 1, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
    /** Who sees it, and whether painted. */
    private final Map<UUID, Boolean> viewers = new HashMap<>();
    private Component text = Component.empty();
    private Mood mood;
    private int pixels = -1;

    /** @param share how much time is left, from 0 to 1 */
    public void update(@NotNull Component text, @NotNull Mood mood, double share) {
        // Both sides are equally long.
        int next = (int) Math.ceil(Math.clamp(share, 0, 1) * FILL_WIDTH / 2) * 2;
        if (mood != this.mood || !text.equals(this.text)) {
            line.name(text.colorIfAbsent(mood.text).font(NAME_FONT));
            plain.name(text);
            plain.color(mood.plain);
        }
        if (mood != this.mood || next != pixels) {
            needle.name(painted(mood, next));
            plain.progress((float) next / FILL_WIDTH);
        }
        this.text = text;
        this.mood = mood;
        pixels = next;
    }

    /** Shows it to a player who does not see it yet. */
    public void show(@NotNull Player player) {
        boolean painted = player.hasMetadata(SkillVfx.LOADED_METADATA);
        Boolean before = viewers.put(player.getUniqueId(), painted);
        if (before != null && before == painted) return;
        if (before != null) remove(player);
        if (painted) {
            player.showBossBar(line);
            player.showBossBar(needle);
        } else {
            player.showBossBar(plain);
        }
    }

    public void hide(@NotNull Player player) {
        if (viewers.remove(player.getUniqueId()) != null) remove(player);
    }

    private void remove(Player player) {
        player.hideBossBar(line);
        player.hideBossBar(needle);
        player.hideBossBar(plain);
    }

    static Component painted(Mood mood, int pixels) {
        TextComponent.Builder bar = Component.text();
        BossHealthBar.tiles(bar, FRAME);
        int start = (FRAME_WIDTH - pixels) / 2;
        bar.append(CombatHud.space(start - FRAME_WIDTH));
        BossHealthBar.fill(bar, mood.fill, pixels);
        int eye = (FRAME_WIDTH - EYE_WIDTH) / 2;
        bar.append(CombatHud.space(eye - start - pixels));
        BossHealthBar.tiles(bar, String.valueOf(mood.eye));
        // Back to the end of the frame, because the client centers the whole line.
        bar.append(CombatHud.space(FRAME_WIDTH - eye - EYE_WIDTH));
        return bar.build().shadowColor(ShadowColor.none());
    }
}
