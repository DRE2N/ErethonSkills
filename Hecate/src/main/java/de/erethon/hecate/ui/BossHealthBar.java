package de.erethon.hecate.ui;

import org.jetbrains.annotations.Nullable;
import java.util.Objects;
import org.bukkit.Bukkit;
import de.erethon.spellbook.api.SpellEffect;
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

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The health of a boss at the top of the screen. Players with the resource pack see it painted: its name in one boss
 * bar whose own strip the pack hides, and in another one the health and how far it is from being broken. Everyone else sees an ordinary red bar.
 */
public final class BossHealthBar {

    private static final Key FONT = Key.key("hecate", "boss_bar");
    private static final Key NAME_FONT = Key.key("hecate", "cast_name");
    private static final TextColor NAME_COLOR = TextColor.color(0xF3DDB0);
    private static final String FRAME = "\ue330\ue331\ue332\ue333";
    // Geometry from tools/boss_bars.py
    private static final int FRAME_WIDTH = 200;
    private static final int FILL_LEFT = 10;
    static final int FILL_WIDTH = 180;
    private static final char FILL = '\ue338';
    private static final char BROKEN_FILL = '\ue340';
    private static final String BREAK_FRAME = "\ue348\ue349\ue34a";
    private static final int BREAK_FRAME_WIDTH = 120;
    static final int BREAK_FILL_WIDTH = 100;
    private static final char BREAK_FILL = '\ue350';
    private static final char BREAK_BROKEN_FILL = '\ue358';
    private static final int WIDEST_PIECE = 5;
    /** Instead of the share, if there is nothing to break. */
    public static final double NOTHING_TO_BREAK = -1;

    private final BossBar name;
    private final BossBar health;
    private final BossBar plain;
    private final BossBar plainBreak = BossBar.bossBar(Component.empty(), 1, BossBar.Color.BLUE, BossBar.Overlay.PROGRESS);
    /** The effects on the boss, right below the bars. */
    private final BossBar effects = BossBar.bossBar(Component.empty(), 0, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
    private final Component plainName;
    private boolean affected;
    /** One line of text below the bars. Its strip is hidden like that of the others. */
    private final BossBar hint = BossBar.bossBar(Component.empty(), 0, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
    private @Nullable Component shownHint;
    /** Who sees it, and whether painted. */
    private final Map<UUID, Boolean> viewers = new HashMap<>();
    private int shown = -1;
    private int shownBreak = -1;
    private boolean broken;

    public BossHealthBar(@NotNull Component name) {
        // The pack hides the strip of purple bars.
        this.name = BossBar.bossBar(name.colorIfAbsent(NAME_COLOR).font(NAME_FONT), 0, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
        health = BossBar.bossBar(Component.empty(), 0, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
        plainName = name.colorIfAbsent(NamedTextColor.WHITE);
        plain = BossBar.bossBar(plainName, 1, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        update(1, false, NOTHING_TO_BREAK);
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
            if (affected) player.showBossBar(effects);
            if (shownHint != null) player.showBossBar(hint);
        } else {
            player.showBossBar(plain);
            if (shownBreak >= 0) player.showBossBar(plainBreak);
        }
    }

    public void hide(@NotNull Player player) {
        if (viewers.remove(player.getUniqueId()) != null) remove(player);
    }

    private void remove(Player player) {
        player.hideBossBar(name);
        player.hideBossBar(health);
        player.hideBossBar(effects);
        player.hideBossBar(hint);
        player.hideBossBar(plain);
        player.hideBossBar(plainBreak);
    }

    /**
     * @param share  the health it has left, from 0 to 1
     * @param broken whether it takes more damage right now, which makes the bars golden
     * @param toBreak how much is left to break, or how long it stays broken, or {@link #NOTHING_TO_BREAK}
     */
    public void update(double share, boolean broken, double toBreak) {
        int pixels = pixels(share, FILL_WIDTH);
        int breakPixels = toBreak < 0 ? -1 : pixels(toBreak, BREAK_FILL_WIDTH);
        if (pixels == shown && breakPixels == shownBreak && broken == this.broken) return;
        boolean changed = breakPixels < 0 != shownBreak < 0;
        shown = pixels;
        shownBreak = breakPixels;
        this.broken = broken;
        health.name(painted(pixels, broken, breakPixels));
        plainBreak.progress(Math.max(0, breakPixels) / (float) BREAK_FILL_WIDTH);
        plainBreak.color(broken ? BossBar.Color.YELLOW : BossBar.Color.BLUE);
        if (changed) viewers.forEach((id, painted) -> {
            Player player = painted ? null : Bukkit.getPlayer(id);
            if (player == null) return;
            if (breakPixels >= 0) player.showBossBar(plainBreak);
            else player.hideBossBar(plainBreak);
        });
        plain.progress((float) pixels / FILL_WIDTH);
        plain.color(broken ? BossBar.Color.YELLOW : BossBar.Color.RED);
    }

    /** Shows the effects on the boss below the bars. Without the pack they stand next to its name. */
    public void effects(@NotNull Collection<SpellEffect> current) {
        boolean any = !EffectStrip.active(current).isEmpty();
        boolean changed = any != affected;
        affected = any;
        effects.name(any ? EffectStrip.centered(current) : Component.empty());
        plain.name(any ? Component.empty().append(plainName).append(EffectStrip.fallback(current)) : plainName);
        if (changed) viewers.forEach((id, painted) -> {
            Player player = painted ? Bukkit.getPlayer(id) : null;
            if (player == null) return;
            if (!any) {
                player.hideBossBar(effects);
                return;
            }
            // The client lists them in the order they came
            player.hideBossBar(hint);
            player.showBossBar(effects);
            if (shownHint != null) player.showBossBar(hint);
        });
    }

    /** Says below the bars what to do right now. Without the pack it only shows while there is something to break.
     *  @param text null to say nothing */
    public void hint(@Nullable Component text) {
        if (Objects.equals(text, shownHint)) return;
        boolean changed = (text == null) != (shownHint == null);
        shownHint = text;
        hint.name(text == null ? Component.empty() : text.font(NAME_FONT));
        plainBreak.name(text == null ? Component.empty() : text);
        if (changed) viewers.forEach((id, painted) -> {
            Player player = painted ? Bukkit.getPlayer(id) : null;
            if (player == null) return;
            if (text != null) player.showBossBar(hint);
            else player.hideBossBar(hint);
        });
    }

    private static int pixels(double share, int width) {
        return share <= 0 ? 0 : Math.clamp((int) Math.ceil(share * width), 1, width);
    }

    /** @param breakPixels below 0 to leave the lower bar out */
    static Component painted(int pixels, boolean broken, int breakPixels) {
        TextComponent.Builder bar = Component.text();
        paint(bar, FRAME, FRAME_WIDTH, broken ? BROKEN_FILL : FILL, pixels);
        if (breakPixels >= 0) {
            int aside = (FRAME_WIDTH - BREAK_FRAME_WIDTH) / 2;
            bar.append(CombatHud.space(aside - FRAME_WIDTH));
            paint(bar, BREAK_FRAME, BREAK_FRAME_WIDTH, broken ? BREAK_BROKEN_FILL : BREAK_FILL, breakPixels);
            bar.append(CombatHud.space(aside));
        }
        return bar.build().shadowColor(ShadowColor.none());
    }

    private static void paint(TextComponent.Builder bar, String frame, int width, char fill, int pixels) {
        tiles(bar, frame);
        bar.append(CombatHud.space(FILL_LEFT - width));
        fill(bar, fill, pixels);
        // Back to the end of the frame, because the client centers the whole line.
        bar.append(CombatHud.space(width - FILL_LEFT - pixels));
    }

    static void tiles(TextComponent.Builder bar, String tiles) {
        for (char tile : tiles.toCharArray()) {
            // The client leaves a pixel after every glyph.
            bar.append(glyph(tile)).append(CombatHud.space(-1));
        }
    }

    /** @param fill the glyph that is one pixel wide, followed by those for the other powers of two */
    static void fill(TextComponent.Builder bar, char fill, int pixels) {
        int left = pixels;
        for (int bit = WIDEST_PIECE; bit >= 0; bit--) {
            while (left >= 1 << bit) {
                bar.append(glyph((char) (fill + bit))).append(CombatHud.space(-1));
                left -= 1 << bit;
            }
        }
    }

    private static Component glyph(char glyph) {
        return Component.text(String.valueOf(glyph), NamedTextColor.WHITE).font(FONT);
    }
}
