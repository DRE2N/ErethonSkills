package de.erethon.hecate.ui;

import de.erethon.spellbook.spells.vfx.SkillVfx;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The health of a boss at the top of the screen. Players with the resource pack see it painted: its name in one boss
 * bar whose own strip the pack hides, and the health below it in another. Everyone else sees an ordinary red bar.
 */
public final class BossHealthBar {

    private static final Key FONT = Key.key("hecate", "boss_bar");
    private static final Key NAME_FONT = Key.key("hecate", "cast_name");
    private static final TextColor NAME_COLOR = TextColor.color(0xF3DDB0);
    private static final String FRAME = "\ue330\ue331\ue332\ue333";
    // Geometry from tools/boss_bars.py
    private static final int FRAME_TILES = 4;
    private static final int FRAME_WIDTH = 200;
    private static final int FILL_LEFT = 10;
    static final int FILL_WIDTH = 180;
    private static final char FILL = '\ue338';
    private static final char BROKEN_FILL = '\ue340';
    private static final int WIDEST_PIECE = 5;

    private final BossBar name;
    private final BossBar health;
    private final BossBar plain;
    /** Who sees it, and whether painted. */
    private final Map<UUID, Boolean> viewers = new HashMap<>();
    private int shown = -1;
    private boolean broken;

    public BossHealthBar(@NotNull Component name) {
        // The pack hides the strip of purple bars.
        this.name = BossBar.bossBar(name.colorIfAbsent(NAME_COLOR).font(NAME_FONT), 0, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
        health = BossBar.bossBar(Component.empty(), 0, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
        plain = BossBar.bossBar(name.colorIfAbsent(NamedTextColor.WHITE), 1, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        update(1, false);
    }

    /** Shows it to a player who does not see it yet. */
    public void show(@NotNull Player player) {
        boolean painted = player.hasMetadata(SkillVfx.LOADED_METADATA);
        Boolean before = viewers.put(player.getUniqueId(), painted);
        if (before != null && before == painted) return;
        if (before != null) remove(player);
        if (painted) {
            player.showBossBar(name);
            player.showBossBar(health);
        } else {
            player.showBossBar(plain);
        }
    }

    public void hide(@NotNull Player player) {
        if (viewers.remove(player.getUniqueId()) != null) remove(player);
    }

    private void remove(Player player) {
        player.hideBossBar(name);
        player.hideBossBar(health);
        player.hideBossBar(plain);
    }

    /**
     * @param share  the health it has left, from 0 to 1
     * @param broken whether it takes more damage right now, which makes the bar golden
     */
    public void update(double share, boolean broken) {
        int pixels = share <= 0 ? 0 : Math.clamp((int) Math.ceil(share * FILL_WIDTH), 1, FILL_WIDTH);
        if (pixels == shown && broken == this.broken) return;
        shown = pixels;
        this.broken = broken;
        health.name(painted(pixels, broken));
        plain.progress((float) pixels / FILL_WIDTH);
        plain.color(broken ? BossBar.Color.YELLOW : BossBar.Color.RED);
    }

    static Component painted(int pixels, boolean broken) {
        TextComponent.Builder bar = Component.text();
        for (int tile = 0; tile < FRAME_TILES; tile++) {
            // The client leaves a pixel after every glyph.
            bar.append(glyph(FRAME.charAt(tile))).append(CombatHud.space(-1));
        }
        bar.append(CombatHud.space(FILL_LEFT - FRAME_WIDTH));
        int left = pixels;
        for (int bit = WIDEST_PIECE; bit >= 0; bit--) {
            while (left >= 1 << bit) {
                bar.append(glyph((char) ((broken ? BROKEN_FILL : FILL) + bit))).append(CombatHud.space(-1));
                left -= 1 << bit;
            }
        }
        // Back to the end of the frame, because the client centers the whole line.
        return bar.append(CombatHud.space(FRAME_WIDTH - FILL_LEFT - pixels)).build().shadowColor(ShadowColor.none());
    }

    private static Component glyph(char glyph) {
        return Component.text(String.valueOf(glyph), NamedTextColor.WHITE).font(FONT);
    }
}
