package de.erethon.hecate.ui;

import de.erethon.hecate.Hecate;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.entity.Display;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import java.util.*;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

public class EntityStatusDisplay {

    // Display render distance is 64 blocks times this factor times the client entity-distance scale.
    private static final float NAMEPLATE_VIEW_RANGE = 0.25f;
    /** Set by plugins for mobs that players have to find. */
    private static final org.bukkit.NamespacedKey NAME_FROM_AFAR = new org.bukkit.NamespacedKey("hecate", "name_from_afar");
    /** Bosses are fought from further away. */
    private static final float BOSS_VIEW_RANGE = 0.75f;
    /** Name, health, effects, the bar of a boss that control skills break, and what the holder shouts. */
    static final int ROWS = 5;
    private static final int STATUS_ROW = 2;
    private static final int BREAKBAR_ROW = 3;
    private static final int SHOUT_ROW = 4;
    private static final float SHOUT_VIEW_RANGE = 0.5f;
    private static final double READING_MARGIN = 3;
    private static final Key SHOUT_FONT = Key.key("hecate", "tooltip");
    private static final TextColor SHOUT_COLOR = TextColor.color(0xE4C58D);
    private static final Color NAMEPLATE_BACKGROUND = Color.fromARGB(155, 18, 17, 23);
    private static final float HEALTH_BAR_CLEARANCE = 0.18f;
    private static final TextReplacementConfig MOB_LEVEL = TextReplacementConfig.builder()
            .match("^Lv\\. ([0-9]+) $").once()
            .replacement((match, text) -> Component.translatable("hecate.combat.mob_level", "Lv.")
                    .append(Component.space())
                    .append(Component.text(match.group(1), TextColor.color(0xF0C984), TextDecoration.BOLD))
                    .append(Component.space()))
            .build();

    private final EntityStatusDisplayManager manager = Hecate.getInstance().getStatusDisplayManager();

    public final LivingEntity holder;
    private final PacketNameplates plates;
    private boolean removed;
    private float healthBarOffset = Float.NaN;
    private Component lastHealthBar;
    private Component status = Component.empty();
    private Component paintedStatus = Component.empty();
    private Component name;
    private Component breakbar = Component.empty();
    private Component shout = Component.empty();
    private Component paintedShout = Component.empty();
    private boolean boss;
    /** Has had a breakbar, which takes the place below the health. */
    private boolean breakable;
    private java.util.function.Supplier<Set<UUID>> modelViewers;
    private double modelHeight;

    public EntityStatusDisplay(LivingEntity holder) {
        this.holder = holder;
        this.plates = new PacketNameplates(this);
        this.boss = holder.getPersistentDataContainer().has(NAME_FROM_AFAR);
        if (!(holder instanceof Player)) holder.setCustomNameVisible(false);
        name = displayName();
        lastHealthBar = getHealth(holder.getHealth(), holder.getMaxHealth());
    }

    public void useModelAnchor(double height, java.util.function.Supplier<Set<UUID>> viewers) {
        modelHeight = height;
        modelViewers = viewers;
    }

    void syncViewers() {
        if (removed) return;
        if (modelViewers == null) plates.track(holder.getTrackedBy());
        else {
            Set<Player> audience = new HashSet<>();
            for (UUID id : modelViewers.get()) {
                Player player = org.bukkit.Bukkit.getPlayer(id);
                if (player != null && player.getWorld() == holder.getWorld()) audience.add(player);
            }
            plates.track(audience);
        }
    }

    public void moveModelAnchor() {
        boolean everyone = (holder.getTicksLived() & 3) == 0;
        if (everyone) syncViewers();
        plates.move(everyone);
    }

    /** From how far away the rows can be read, with room for clients that see further than usual. */
    double reach(int mask) {
        return 64 * READING_MARGIN * (boss ? BOSS_VIEW_RANGE : (mask & 1 << SHOUT_ROW) != 0 ? SHOUT_VIEW_RANGE : NAMEPLATE_VIEW_RANGE);
    }

    boolean detached() { return modelViewers != null; }
    double anchorHeight() { return modelHeight + HEALTH_BAR_CLEARANCE; }
    void untrack(Player player) { plates.hide(player); }
    void refresh(Player player) { plates.refresh(player); }

    TextDisplay createLine(int row) {
        TextDisplay display = holder.getWorld().createEntity(holder.getLocation(), TextDisplay.class);
        display.setAlignment(TextDisplay.TextAlignment.CENTER);
        display.setBillboard(Display.Billboard.VERTICAL);
        display.setDefaultBackground(false);
        display.setBackgroundColor(row == 0 ? NAMEPLATE_BACKGROUND : Color.fromARGB(0, 1, 1, 1));
        display.setViewRange(boss ? BOSS_VIEW_RANGE : row == SHOUT_ROW ? SHOUT_VIEW_RANGE : NAMEPLATE_VIEW_RANGE);
        display.setDisplayHeight(0.1f);
        display.setDisplayWidth(0.1f);
        if (detached()) display.setTeleportDuration(1);
        display.setShadowed(row == SHOUT_ROW);
        if (row == STATUS_ROW) display.setLineWidth(2 * EffectStrip.WIDTH); // Never in two lines
        return display;
    }

    Component text(int row) {
        return switch (row) { case 0 -> name; case 1 -> lastHealthBar; case BREAKBAR_ROW -> breakbar; case SHOUT_ROW -> shout; default -> status; };
    }

    /** Without the resource pack, the letters of its font would be boxes. */
    Component text(int row, Player viewer) {
        if ((row != SHOUT_ROW && row != STATUS_ROW) || !CombatHud.painted(viewer)) return text(row);
        return row == SHOUT_ROW ? paintedShout : paintedStatus;
    }

    /** Shows a few words right above the name for a moment. */
    public void shout(Component words, int ticks) {
        if (removed) return;
        Component next = words.colorIfAbsent(SHOUT_COLOR);
        shout = next;
        paintedShout = next.font(SHOUT_FONT);
        plates.changed(SHOUT_ROW);
        new BukkitRunnable() {
            @Override
            public void run() {
                if (removed || shout != next) return;
                shout = Component.empty();
                paintedShout = Component.empty();
                plates.changed(SHOUT_ROW);
            }
        }.runTaskLater(Hecate.getInstance(), ticks);
    }

    void layout(TextDisplay display, int row) {
        float offset = 0;
        if (!detached()) {
            var entity = ((CraftEntity) holder).getHandle();
            var rider = ((CraftEntity) display).getHandle();
            double ridingY = entity.getPassengerRidingPosition(rider).y - rider.getVehicleAttachmentPoint(entity).y;
            offset = (float)(entity.getBoundingBox().maxY - ridingY) + HEALTH_BAR_CLEARANCE;
        }
        position(display, offset + (row == 0 ? 0.31f : row == STATUS_ROW ? (breakable ? -0.23f : 0.17f) : row == BREAKBAR_ROW ? -0.11f : row == SHOUT_ROW ? 0.46f : 0),
                row == 0 ? 0.5f : row == 1 || row == BREAKBAR_ROW ? 0.65f : 0.4f);
    }

    void updateLayout() {
        float height = (float) holder.getHeight();
        if (height != healthBarOffset) {
            healthBarOffset = height;
            plates.layoutChanged();
        }
    }

    private void position(TextDisplay display, float y, float scale) {
        display.setTransformation(new Transformation(new Vector3f(0, y, 0),
                new AxisAngle4f(), new Vector3f(scale), new AxisAngle4f()));
    }

    /**
     * Shows below the health how far a boss is from being broken.
     *
     * @param share how much is left to break, or how long it stays broken, from 0 to 1
     */
    public void showBreakbar(double share, boolean broken) {
        if (!boss) {
            boss = true;
            plates.viewRange(BOSS_VIEW_RANGE);
        }
        if (!breakable) {
            breakable = true;
            plates.layoutChanged();
        }
        setBreakbar(PrecomputedHealthDisplay.breakbar(share, broken));
    }

    public void hideBreakbar() {
        setBreakbar(Component.empty());
    }

    private void setBreakbar(Component next) {
        if (removed || breakbar == next) return;
        breakbar = next;
        plates.changed(BREAKBAR_ROW);
    }

    public void updateDisplayName() {
        Component next = displayName();
        if (!next.equals(name)) { name = next; plates.changed(0); }
    }

    private Component displayName() {
        Component name = holder.teamDisplayName();
        return holder instanceof Player ? name : name.replaceText(MOB_LEVEL);
    }

    void updateHealthDisplay() {
        if (removed || !holder.isValid()) {
            return;
        }
        Component bar = getHealth(holder.getHealth(), holder.getMaxHealth());
        if (lastHealthBar != bar) {
            lastHealthBar = bar;
            plates.changed(1);
        }
    }

    public void updateStatusDisplay() {
        if (holder.getEffects().isEmpty()) {
            setStatus(Component.empty());
            manager.unmarkForTicking(this);
            return;
        }
        if (holder.isChanneling()) {
            return;
        }
        Component[] formatted = EffectDisplayFormatter.formatEffects(holder.getEffects());
        setStatus(EffectDisplayFormatter.combineEffects(formatted[0], formatted[1]), EffectStrip.nameplate(holder.getEffects()));
        manager.markForTicking(this);
    }

    public void showText(Component component, int duration) {
        setStatus(component);
        new BukkitRunnable() {
            @Override
            public void run() {
                updateStatusDisplay();
            }
        }.runTaskLater(Hecate.getInstance(), duration);
    }

    private void setStatus(Component next) {
        setStatus(next, next);
    }

    /** @param painted the same for players with the resource pack */
    private void setStatus(Component next, Component painted) {
        if (!status.equals(next) || !paintedStatus.equals(painted)) {
            status = next;
            paintedStatus = painted;
            plates.changed(STATUS_ROW);
        }
    }

    public void onTick() {
        if (removed || holder.isDead() || !holder.isValid()) {
            manager.unmarkForTicking(this);
            manager.removeStatusDisplay(holder);
            return;
        }
        updateStatusDisplay();
    }

    public Component getHealth(double currentHealth, double maxHealth) {
        double healthPercentage = maxHealth > 0 ? currentHealth / maxHealth : 0.0;
        return PrecomputedHealthDisplay.getComponentAt(healthPercentage);
    }

    public void updateChannelProgress(int current, int max) {
        if (!holder.isChanneling()) {
            return;
        }
        Component channelText = PrecomputedChannelDisplay.getComponentAt(current, max);
        setStatus(channelText);
    }

    public void remove() {
        plates.close();
        manager.unmarkForTicking(this);
        removed = true;
    }
}
