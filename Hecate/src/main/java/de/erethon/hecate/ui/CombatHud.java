package de.erethon.hecate.ui;

import de.erethon.hecate.classes.Traitline;
import de.erethon.hecate.combat.DodgeConfig;
import de.erethon.hecate.combat.DodgeState;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.util.HSVLike;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.translation.GlobalTranslator;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Painted combat console in the action bar: a plate that covers the vanilla hotbar, with health,
 * energy and dodge pips on its upper row and one socket under every hotbar slot.
 *
 * <p>Every part returns to the line's origin after drawing, so the whole line has no width and
 * the client centers its origin on the screen. Each part is then placed relative to that center.
 */
public final class CombatHud {
    private static final int STEPS = 20;
    // Geometry from the combat HUD bitmap generator. The first 10 pixels hold the icon.
    private static final int GLYPH_WIDTH = 84;
    private static final int BAR_LEFT = 10;
    private static final int BAR_ADVANCE = GLYPH_WIDTH + 1;
    private static final TextColor VALUE_COLOR = TextColor.color(0xEDE6D6);
    private static final ShadowColor VALUE_SHADOW = ShadowColor.shadowColor(0xD00E1117);
    private static final Key SPACE_FONT = Key.key("hecate:combat_space");
    /** Pack font for the numbers and dodge pips; its text face is the menus' Alegreya Sans at size 9. */
    public static final Key TEXT_FONT = Key.key("hecate:combat_text");
    // Each 16x36 bitmap cell has a faint last texel to keep its advance at 4 + 1.
    static final int NUMBER_ADVANCE = 5;
    private static final Key CAST_FONT = Key.key("hecate:combat_cast");
    /**
     * Bars and cooldown sweeps that the pack's text shader paints and animates. Their text colour
     * carries the values, see {@link Live}.
     */
    private static final Key LIVE_FONT = Key.key("hecate:combat_live");
    private static final String HEALTH_FILL = "\ue320";
    private static final String ENERGY_FILL = "\ue321";
    private static final String HEALTH_CHANGE = "\ue322";
    private static final String ENERGY_CHANGE = "\ue323";
    private static final String COOLDOWN = "\ue324";
    private static final String CHARGE = "\ue325";
    private static final String CHARGE_WIDE = "\ue326";

    /** The console plate, cut into tiles because the client drops glyphs wider than its atlas. */
    private static final Key FRAME_FONT = Key.key("hecate:combat_frame");
    private static final int FRAME_TILES = 4;
    private static final int FRAME_TILE_WIDTH = 57;
    private static final int FRAME_HALF = FRAME_TILES * FRAME_TILE_WIDTH / 2;
    /** With an offhand item the plate is wider, because the client draws that slot next to the hotbar. */
    private static final int WIDE_TILE_WIDTH = 61;
    private static final int WIDE_HALF = FRAME_TILES * WIDE_TILE_WIDTH / 2;
    /** Unfold stages of the plate; the last one is the finished console. */
    public static final int FRAME_COUNT = 7;
    public static final int FRAME_FULL = FRAME_COUNT - 1;
    private static final Component[] FRAMES = frames(0xE300, FRAME_HALF);
    private static final Component[] WIDE_FRAMES = frames(0xE350, WIDE_HALF);
    /** Sockets: the plate has a window over every hotbar slot so the items show through it. */
    private static final int SOCKET_LEFT = -89;
    private static final int SOCKET_STEP = 20;
    private static final int SOCKET_ADVANCE = 19;
    private static final Component CLOSED_SOCKET = Component.text("\ue31c").font(FRAME_FONT).shadowColor(ShadowColor.none());
    private static final Component ULTIMATE_RIM = Component.text("\ue31d").font(FRAME_FONT).shadowColor(ShadowColor.none());
    /** Bare plate over a slot the class never puts a spell in. */
    private static final Component NO_SOCKET = Component.text("\ue31e").font(FRAME_FONT).shadowColor(ShadowColor.none());

    /** Grey film over a skill that needs more energy than there is. */
    private static final Component VEIL = Component.text("\ue31f").font(FRAME_FONT).shadowColor(ShadowColor.none());

    /** Short spell messages sit just above the console instead of replacing it. */
    private static final Key NOTICE_FONT = Key.key("hecate:combat_notice");
    private static final double NOTICE_SIZE = 10.0;

    /** The vanilla bubbles, because the plate covers the place where the client draws them. */
    private static final Key AIR_FONT = Key.key("hecate:combat_air");
    private static final int AIR_BUBBLES = 10;
    private static final int AIR_LEFT = 10;
    private static final int AIR_STEP = 8;
    // What the client advances for the two sprites: their visible width and one more pixel.
    private static final int AIR_ADVANCE = 10;
    private static final int AIR_EMPTY_ADVANCE = 8;
    private static final TextColor AIR_COLOR = TextColor.color(0x6FC3E8);

    private static final int PIP_ADVANCE = 8;
    private static final Component GAP = Component.text("   ");
    private static final String PIP = "";
    private static final TextColor DODGE_READY = TextColor.color(0xF2D16B);
    private static final TextColor DODGE_EMPTY = TextColor.color(0x555555);
    private static final TextColor DODGE_EMPTY_PAINTED = TextColor.color(0x3A4048);

    // Advance of Alegreya Sans characters in thousandths of an em, as the client lays them out.
    private static final String NOTICE_CHARS = " !\"#$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`abcdefghijklmnopqrstuvwxyz{|}~\u00c4\u00d6\u00dc\u00e4\u00f6\u00fc\u00df\u00e9\u00e8\u00e0\u00e1\u00e2\u00ea\u00ee\u00f4\u00fb\u00e7\u00f1\u2013\u2014\u2026\u2019\u2018\u201c\u201d\u201e\u00b0\u00b7\u00d7";
    private static final short[] NOTICE_WIDTHS = {165, 256, 280, 516, 428, 824, 694, 166, 288, 306, 374, 480, 229, 307, 229, 287, 528, 344, 455, 412, 481, 418, 470, 417, 474, 470, 229, 229, 480, 480, 480, 331, 825, 578, 537, 520, 646, 482, 434, 600, 684, 268, 310, 547, 416, 789, 683, 635, 520, 639, 555, 472, 490, 626, 564, 893, 594, 528, 528, 288, 287, 288, 424, 450, 389, 462, 514, 385, 518, 461, 303, 487, 520, 242, 265, 456, 247, 800, 516, 491, 509, 510, 323, 370, 319, 510, 423, 674, 435, 427, 412, 288, 314, 288, 480, 578, 635, 626, 462, 491, 510, 564, 461, 461, 462, 462, 462, 461, 242, 491, 510, 385, 516, 476, 929, 581, 167, 167, 298, 296, 360, 293, 229, 480};

    private CombatHud() { }

    /**
     * Health and energy with one pip per dodge between them. The pips sit in the middle to keep
     * both bars in place.
     *
     * @param frame  unfold stage of the console plate, {@link #FRAME_FULL} once it has opened
     * @param slots  which spell slots hold a spell, one bit per slot from 0 to 7
     * @param planned which slots the class fills once every spell is unlocked; the rest have no socket
     * @param ultimate the slot of the ultimate, or -1
     * @param notice a short spell message to show above the console, or null
     * @param live   bar and cooldown state of this player's console
     */
    public static Component render(Player player, Traitline traitline, DodgeState dodge, DodgeConfig config,
                                   int frame, int slots, int planned, int ultimate, Component notice, Live live) {
        live.wide = !player.getInventory().getItemInOffHand().isEmpty();
        List<Object> shown = shown(player, traitline, dodge, config, frame, slots, planned, ultimate, notice, live);
        if (!shown.equals(live.shown)) {
            live.shown = shown;
            live.line = draw(player, traitline, dodge, config, frame, slots, planned, ultimate, notice, live);
        }
        return live.line;
    }

    /**
     * Everything the line depends on. This runs every tick and most of the time nothing changed, while the line has
     * a hundred components. Whatever is added to the line has to be here too.
     */
    private static List<Object> shown(Player player, Traitline traitline, DodgeState dodge, DodgeConfig config,
                                      int frame, int slots, int planned, int ultimate, Component notice, Live live) {
        boolean painted = painted(player);
        long now = player.getWorld().getGameTime();
        double health = Math.max(0, player.getHealth());
        double maxHealth = Math.max(0, player.getMaxHealth());
        int energy = Math.max(0, player.getEnergy());
        int maxEnergy = Math.max(0, player.getMaxEnergy());
        List<Object> shown = new ArrayList<>(48);
        shown.add(painted);
        shown.add(live.wide);
        shown.add(frame);
        shown.add(slots | planned << 8 | (ultimate + 1) << 16);
        shown.add(notice);
        shown.add(notice == null ? null : player.locale());
        shown.add(traitline.getEnergyColor());
        shown.add(config.isEnabled() ? dodge.getMaxDodges(config) : -1);
        shown.add(config.isEnabled() ? dodge.getDodges(config) : -1);
        shown.add(config.getMaxEndurance() / config.getCost());
        shown.add(Math.round(health));
        shown.add(Math.round(maxHealth));
        shown.add(energy);
        shown.add(maxEnergy);
        shown.add(bubbles(player.getRemainingAir(), player.getMaximumAir()));
        if (painted) {
            if (frame >= FRAME_FULL) {
                live.health.update(share(health, maxHealth), now);
                live.energy.update(share(energy, maxEnergy), now);
                live.health.addTo(shown);
                live.energy.addTo(shown);
                live.addTo(shown, now);
            }
            shown.add(live.castName != null && player.getTicksLived() < live.castUntil ? live.castName : null);
        } else {
            shown.add(step(health, maxHealth));
            shown.add((int) Math.round(live.charged(now) * STEPS));
        }
        for (SpellEffect effect : player.getEffects()) {
            shown.add(effect.data);
            shown.add(effect.getStacks());
            shown.add((effect.getTicksLeft() + 19) / 20); // Only shown in seconds or longer, never below one
        }
        return shown;
    }

    private static Component draw(Player player, Traitline traitline, DodgeState dodge, DodgeConfig config,
                                  int frame, int slots, int planned, int ultimate, Component notice, Live live) {
        Component sockets = frame >= FRAME_FULL
                ? Component.empty().append(sockets(slots, planned, ultimate)).append(live.veils()).append(live.sweeps(player.getWorld().getGameTime()))
                : Component.empty();
        if (!config.isEnabled()) {
            return render(player, traitline, painted(player) ? space(12) : GAP, 12, frame, sockets, notice, live);
        }
        int pips = Math.max(1, (int) Math.floor(config.getMaxEndurance() / config.getCost() + 1e-9));
        int left = Math.min(pips, dodge.getMaxDodges(config));
        int ready = Math.min(left, dodge.getDodges(config));
        if (painted(player)) {
            // The bars stay in place when a player can store fewer dodges than usual.
            int missing = PIP_ADVANCE * (pips - left);
            Component indicator = Component.empty().font(TEXT_FONT).append(space(5 + missing / 2))
                    .append(Component.text(PIP.repeat(ready), DODGE_READY).shadowColor(VALUE_SHADOW))
                    .append(Component.text(PIP.repeat(left - ready), DODGE_EMPTY_PAINTED).shadowColor(ShadowColor.none()))
                    .append(space(4 + missing - missing / 2));
            return render(player, traitline, indicator, 9 + PIP_ADVANCE * pips, frame, sockets, notice, live);
        }
        StringBuilder full = new StringBuilder();
        StringBuilder empty = new StringBuilder();
        for (int i = 0; i < left; i++) {
            (i < ready ? full : empty).append('◆');
        }
        Component indicator = Component.empty().append(GAP)
                .append(Component.text(full.toString(), DODGE_READY).shadowColor(ShadowColor.none()))
                .append(Component.text(empty.toString(), DODGE_EMPTY).shadowColor(ShadowColor.none()))
                .append(GAP);
        return render(player, traitline, indicator, 0, frame, sockets, notice, live);
    }

    /** Only the console plate at one unfold stage, for the closing animation after combat mode ends. */
    public static Component plate(int frame, Live live) {
        return (live.wide ? WIDE_FRAMES : FRAMES)[Math.clamp(frame, 0, FRAME_FULL)];
    }

    /** Whether the player has the merged Erethon pack with the painted HUD fonts. */
    public static boolean painted(Player player) {
        return player.hasMetadata(SkillVfx.LOADED_METADATA);
    }

    private static Component render(Player player, Traitline traitline, Component middle, int middleWidth,
                                    int frame, Component sockets, Component notice, Live live) {
        double health = Math.max(0, player.getHealth());
        double maxHealth = Math.max(0, player.getMaxHealth());
        int energy = Math.max(0, player.getEnergy());
        int maxEnergy = Math.max(0, player.getMaxEnergy());
        int healthStep = step(health, maxHealth);
        int energyStep = step(energy, maxEnergy);
        TextColor energyColor = traitline.getEnergyColor() == null ? NamedTextColor.AQUA : traitline.getEnergyColor();

        if (!painted(player)) {
            double charged = live.charged(player.getWorld().getGameTime());
            if (charged >= 0) return textBar((int) Math.round(charged * STEPS), energyColor);
            return Component.empty()
                    .append(textBar(healthStep, NamedTextColor.RED))
                    .append(Component.text(" " + amount(health) + "/" + amount(maxHealth), NamedTextColor.WHITE)
                            .shadowColor(ShadowColor.none()))
                    .append(middle)
                    .append(textBar(energyStep, energyColor))
                    .append(Component.text(" " + energy + "/" + maxEnergy, NamedTextColor.WHITE))
                    .append(airText(bubbles(player.getRemainingAir(), player.getMaximumAir())))
                    .append(EffectStrip.fallback(player.getEffects()));
        }

        Component line = Component.empty().append(plate(frame, live)).append(sockets);
        if (frame >= FRAME_FULL) {
            long now = player.getWorld().getGameTime();
            line = line.append(live.charge(now, energyColor));
            int total = 2 * BAR_ADVANCE + middleWidth;
            int start = -total / 2;
            line = line.append(space(start))
                    .append(centeredBar(live.health.fill(HEALTH_FILL, 0), live.health.change(HEALTH_CHANGE),
                            amount(health) + "/" + amount(maxHealth)))
                    .append(middle)
                    .append(centeredBar(live.energy.fill(ENERGY_FILL, rgb565(energyColor)), live.energy.change(ENERGY_CHANGE),
                            energy + "/" + maxEnergy))
                    .append(space(-start - total));
        }
        line = line.append(air(bubbles(player.getRemainingAir(), player.getMaximumAir())));
        if (live.castName != null && player.getTicksLived() < live.castUntil) {
            line = line.append(live.castName);
        }
        if (notice != null) line = line.append(centeredMessage(player, notice, NOTICE_FONT));
        return line.append(EffectStrip.render(player.getEffects()));
    }

    /** Full bubbles out of {@link #AIR_BUBBLES}, or -1 while there is nothing to show because the player has all their air. */
    static int bubbles(int air, int maximum) {
        if (maximum <= 0 || air >= maximum) return -1;
        return Math.clamp((int) Math.ceil(air * (double) AIR_BUBBLES / maximum), 0, AIR_BUBBLES);
    }

    /** The bubbles just above the plate, over their vanilla place. They run out from the left. Returns to the origin. */
    static Component air(int bubbles) {
        if (bubbles < 0) return Component.empty();
        Component result = Component.empty().append(space(AIR_LEFT));
        for (int i = 0; i < AIR_BUBBLES; i++) {
            boolean full = i >= AIR_BUBBLES - bubbles;
            result = result.append(Component.text(full ? "\ue630" : "\ue631").font(AIR_FONT).shadowColor(ShadowColor.none()))
                    .append(space(AIR_STEP - (full ? AIR_ADVANCE : AIR_EMPTY_ADVANCE)));
        }
        return result.append(space(-AIR_LEFT - AIR_BUBBLES * AIR_STEP));
    }

    private static Component airText(int bubbles) {
        if (bubbles < 0) return Component.empty();
        return Component.text(" " + "●".repeat(bubbles), AIR_COLOR)
                .append(Component.text("○".repeat(AIR_BUBBLES - bubbles), NamedTextColor.DARK_GRAY));
    }

    /** Translates first: the width has to come from the words the player sees, not from the translation key. */
    private static Component centeredMessage(Player player, Component source, Key font) {
        Component message = GlobalTranslator.render(source, player.locale());
        int width = (int) Math.round(noticeWidth(PlainTextComponentSerializer.plainText().serialize(message)));
        return Component.empty().append(space(-width / 2))
                .append(Component.empty().font(font).append(message))
                .append(space(width / 2 - width));
    }

    private static Component centeredBar(Component bar, Component change, String text) {
        TextComponent value = Component.text(text, VALUE_COLOR).font(TEXT_FONT).shadowColor(VALUE_SHADOW);
        int textAdvance = text.length() * NUMBER_ADVANCE;
        int left = BAR_LEFT + Math.max(0, (GLYPH_WIDTH - BAR_LEFT - textAdvance) / 2);
        return Component.empty().append(bar)
                .append(space(-BAR_ADVANCE))
                .append(change)
                .append(space(-BAR_ADVANCE + left))
                .append(value)
                .append(space(BAR_ADVANCE - left - textAdvance));
    }

    static double noticeWidth(String text) {
        return em(text) * NOTICE_SIZE;
    }

    private static double em(String text) {
        double em = 0;
        for (int i = 0; i < text.length(); i++) {
            int index = NOTICE_CHARS.indexOf(text.charAt(i));
            em += (index < 0 ? 500 : NOTICE_WIDTHS[index]) / 1000.0;
        }
        return em;
    }

    /**
     * Closes the sockets of spells still locked, covers slots the class never uses with bare plate
     * and rims the ultimate's socket; returns to the origin.
     */
    private static Component sockets(int slots, int planned, int ultimate) {
        Component result = Component.empty();
        for (int slot = 0; slot < 8; slot++) {
            boolean open = (slots & (1 << slot)) != 0;
            if (open && slot != ultimate) continue;
            Component glyph = open ? ULTIMATE_RIM : (planned & (1 << slot)) != 0 ? CLOSED_SOCKET : NO_SOCKET;
            int x = SOCKET_LEFT + SOCKET_STEP * slot;
            result = result.append(space(x)).append(glyph).append(space(-x - SOCKET_ADVANCE));
        }
        return result;
    }

    private static Component[] frames(int firstGlyph, int half) {
        Component[] result = new Component[FRAME_COUNT];
        for (int frame = 0; frame < FRAME_COUNT; frame++) {
            Component plate = Component.empty().append(space(-half));
            for (int tile = 0; tile < FRAME_TILES; tile++) {
                // Each tile advances one pixel past its art; step back so the tiles meet.
                plate = plate.append(Component.text(String.valueOf((char) (firstGlyph + frame * FRAME_TILES + tile)))
                                .font(FRAME_FONT).shadowColor(ShadowColor.none()))
                        .append(space(-1));
            }
            result[frame] = plate.append(space(-half));
        }
        return result;
    }

    static Component space(int pixels) {
        if (pixels == 0) return Component.empty();
        StringBuilder glyphs = new StringBuilder();
        int remaining = Math.abs(pixels);
        int first = pixels < 0 ? 0xE288 : 0xE280;
        // The space font has powers of two up to 128; larger gaps repeat the widest one.
        while (remaining > 255) {
            glyphs.append((char) (first + 7));
            remaining -= 128;
        }
        for (int bit = 0; remaining != 0; bit++, remaining >>= 1) {
            if ((remaining & 1) != 0) glyphs.append((char) (first + bit));
        }
        return Component.text(glyphs.toString()).font(SPACE_FONT);
    }

    private static Component textBar(int twentyStep, TextColor color) {
        int filled = (twentyStep + 1) / 2;
        return Component.text("■".repeat(filled), color)
                .append(Component.text("□".repeat(10 - filled), NamedTextColor.DARK_GRAY));
    }

    private static int step(double value, double maximum) {
        if (value <= 0 || maximum <= 0) return 0;
        return Math.clamp((int) Math.ceil(value / maximum * STEPS), 1, STEPS);
    }

    private static String amount(double value) {
        return Long.toString(Math.round(value));
    }

    /** Share of the bar as a byte; anything above zero shows at least a sliver. */
    private static int share(double value, double maximum) {
        if (value <= 0 || maximum <= 0) return 0;
        return Math.clamp(Math.round(value / maximum * 255), 1, 255);
    }

    private static int rgb565(TextColor color) {
        return (color.red() >> 3) << 11 | (color.green() >> 2) << 5 | color.blue() >> 3;
    }

    private static Component live(String glyph, int data) {
        return Component.text(glyph).font(LIVE_FONT).color(TextColor.color(data & 0xFFFFFF)).shadowColor(ShadowColor.none());
    }

    /** The shader's clock: the world's game time within a day, as the client keeps it. */
    private static int dayTick(long gameTime) {
        return (int) Math.floorMod(gameTime, 24000L);
    }

    /**
     * What the shader needs to animate one player's console. The client animates from the values
     * on its own, so the line only changes, and is only resent, when a value does.
     */
    public static final class Live {
        /** Sockets 0 to 7, then the casting item. */
        public static final int COOLDOWN_SLOTS = 9;
        private static final int KEEPALIVE_TICKS = 20;
        /** The shader's ready flash after a cooldown ends. */
        private static final int READY_TICKS = 16;
        private static final int MAX_COOLDOWN_STEPS = 511;
        /** The shader's burst, or its fading pieces, after a charge ends. */
        private static final int CHARGE_END_TICKS = 16;
        private static final int CHARGE_MAX = 63;

        private final Track health = new Track(0);
        private final Track energy = new Track(STEADY_LOSS);
        private final long[] cooldownEnd = new long[COOLDOWN_SLOTS];
        private final int[] cooldownSteps = new int[COOLDOWN_SLOTS];
        /** Slots whose skill needs more energy than there is, one bit each. */
        private int lacking;
        /** The last line and what it was drawn from. */
        private List<Object> shown;
        private Component line;
        private Component sent;
        private boolean wide;
        private int sentAt;
        private Component castName;
        private long castUntil;
        /** The tick the ultimate is charged, or the one its charge broke off. */
        private long chargeTick;
        private int chargeTicks;
        /** How far the charge got before it broke off, or -1. */
        private double chargeBroken = -1;

        public void showCast(Player player, Component name, long untilTick) {
            castName = name == null ? null : centeredMessage(player, name, CAST_FONT);
            castUntil = untilTick;
        }

        /** The windup of an ultimate begins. The shader shows it until it bursts on its own. */
        public void startCharge(long now, int ticks) {
            chargeTick = now + ticks;
            chargeTicks = ticks;
            chargeBroken = -1;
        }

        /** The ultimate did not fire. */
        public void breakCharge(long now) {
            if (chargeTicks == 0) return;
            chargeBroken = Math.clamp(1 - (chargeTick - now) / (double) chargeTicks, 0, 1);
            chargeTick = now;
        }

        public void clearCharge() {
            chargeTicks = 0;
        }

        /** Share of a running charge, or -1. */
        private double charged(long now) {
            if (chargeTicks == 0 || chargeBroken >= 0 || now >= chargeTick) return -1;
            return Math.clamp(1 - (chargeTick - now) / (double) chargeTicks, 0, 1);
        }

        private Component charge(long now, TextColor color) {
            if (chargeTicks == 0 || now > chargeTick + CHARGE_END_TICKS) return Component.empty();
            boolean broken = chargeBroken >= 0;
            int amount = broken ? (int) Math.round(chargeBroken * CHARGE_MAX) : Math.min(chargeTicks, CHARGE_MAX);
            HSVLike hsv = color.asHSV();
            int hue = (int) (hsv.h() * 64) & 63;
            int saturation = broken ? 0 : Math.clamp(Math.round(hsv.s() * 7), 1, 7);
            int data = (dayTick(chargeTick) & 127) << 17 | amount << 11 | hue << 5 | saturation << 2;
            int half = wide ? WIDE_HALF : FRAME_HALF;
            return Component.empty().append(space(-half)).append(live(wide ? CHARGE_WIDE : CHARGE, data)).append(space(-half - 1));
        }

        /**
         * Reports a slot's cooldown. Small drifts are ignored so the line stays the same while it runs.
         *
         * @param remainingTicks ticks until the slot is ready, 0 or less when it is
         * @param totalTicks     full length of the cooldown
         */
        public void cooldown(int slot, long now, long remainingTicks, long totalTicks) {
            if (slot < 0 || slot >= COOLDOWN_SLOTS) return;
            if (remainingTicks <= 0) {
                // Ended early, so the sweep finishes now and flashes.
                if (cooldownEnd[slot] > now) cooldownEnd[slot] = now;
                return;
            }
            long end = now + remainingTicks;
            int steps = (int) Math.clamp((Math.max(totalTicks, remainingTicks) + 9) / 10, 1, MAX_COOLDOWN_STEPS);
            if (Math.abs(end - cooldownEnd[slot]) > 2 || steps != cooldownSteps[slot]) {
                cooldownEnd[slot] = end;
                cooldownSteps[slot] = steps;
            }
        }

        /** Whether the skill in a slot needs more energy than the player has. */
        public void lacksEnergy(int slot, boolean lacks) {
            if (lacks) lacking |= 1 << slot;
            else lacking &= ~(1 << slot);
        }

        /**
         * Whether the line has to go out: it changed, or the client would start fading the last one.
         *
         * @param serverTick not the time of the world, which can be far behind in the next one
         */
        public boolean shouldSend(Component line, int serverTick) {
            if (line.equals(sent) && serverTick - sentAt < KEEPALIVE_TICKS) return false;
            sent = line;
            sentAt = serverTick;
            return true;
        }

        /** Something else took the action bar; send the console again next time. */
        public void forget() {
            sent = null;
        }

        /** The charge and the sweeps, as far as they are still visible. */
        private void addTo(List<Object> shown, long now) {
            boolean charging = chargeTicks != 0 && now <= chargeTick + CHARGE_END_TICKS;
            shown.add(charging ? chargeTick : null);
            shown.add(charging ? chargeTicks : null);
            shown.add(charging ? chargeBroken : null);
            shown.add(lacking);
            for (int slot = 0; slot < COOLDOWN_SLOTS; slot++) {
                boolean visible = cooldownEnd[slot] != 0 && now <= cooldownEnd[slot] + READY_TICKS;
                shown.add(visible ? cooldownEnd[slot] : null);
                shown.add(visible ? cooldownSteps[slot] : null);
            }
        }

        private Component veils() {
            Component result = Component.empty();
            for (int slot = 0; slot < COOLDOWN_SLOTS; slot++) {
                if ((lacking & 1 << slot) == 0) continue;
                int x = SOCKET_LEFT + SOCKET_STEP * slot;
                result = result.append(space(x)).append(VEIL).append(space(-x - SOCKET_ADVANCE));
            }
            return result;
        }

        private Component sweeps(long now) {
            Component result = Component.empty();
            for (int slot = 0; slot < COOLDOWN_SLOTS; slot++) {
                if (cooldownEnd[slot] == 0 || now > cooldownEnd[slot] + READY_TICKS) continue;
                int data = dayTick(cooldownEnd[slot]) << 9 | cooldownSteps[slot];
                int x = SOCKET_LEFT + SOCKET_STEP * slot;
                result = result.append(space(x)).append(live(COOLDOWN, data)).append(space(-x - SOCKET_ADVANCE));
            }
            return result;
        }
    }

    /** A bar's value and the value it had before its last change, which the shader drains or flashes. */
    private static final class Track {
        private int value = -1;
        private int before;
        private long changedAt;
        private final int steadyLoss;

        Track(int steadyLoss) {
            this.steadyLoss = steadyLoss;
        }

        void update(int next, long now) {
            if (value < 0) {
                value = before = next;
                changedAt = now - CHANGE_TICKS_LIMIT;
                return;
            }
            if (next != value) {
                // A loss keeps draining from where the shader shows it now.
                int lost = Math.max(value, shownBefore(now));
                // One that runs out bit by bit would otherwise drag everything it lost behind it.
                boolean steady = lost == value && value - next <= steadyLoss;
                before = next >= value ? value : steady ? next : lost;
                value = next;
                changedAt = now;
            } else if (before != value && now - changedAt > CHANGE_TICKS_LIMIT) {
                // The shader's clock for changes wraps after 256 ticks; settle long before.
                before = value;
            }
        }

        private void addTo(List<Object> shown) {
            shown.add(value);
            shown.add(before);
            shown.add(changedAt);
        }

        private int shownBefore(long now) {
            long since = now - changedAt;
            if (before <= value || since > CHANGE_TICKS_LIMIT) return value;
            double t = Math.clamp((since - 7) / 11.0, 0, 1);
            t = t * t * (3 - 2 * t);
            return (int) Math.round(before + (value - before) * t);
        }

        Component fill(String glyph, int extra) {
            return live(glyph, value << 16 | extra);
        }

        Component change(String glyph) {
            return live(glyph, value << 16 | before << 8 | (dayTick(changedAt) & 255));
        }
    }

    /** Losses up to this share of the bar, as a byte, are not shown as a blow. */
    private static final int STEADY_LOSS = 6;
    /** The shader stops drawing a bar change this long after it. */
    private static final int CHANGE_TICKS_LIMIT = 40;
}
