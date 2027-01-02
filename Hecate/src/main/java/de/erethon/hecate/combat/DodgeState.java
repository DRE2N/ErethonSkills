package de.erethon.hecate.combat;

import org.bukkit.Input;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;

/**
 * Shared character endurance for travel and combat.
 */
public final class DodgeState {

    /** The two keys of a chord rarely arrive in the same tick, so the direction may follow sneak this late. */
    private static final long CHORD_MILLIS = 150;

    private double endurance;
    private double recovery = 1;
    private boolean locked;
    private int limit = Integer.MAX_VALUE;
    private @Nullable BooleanSupplier limited;
    enum Tap { LEFT, RIGHT, BACK, SPRINT, SNEAK }
    private Tap lastTap;
    private long lastPress = Long.MIN_VALUE;
    private long sneakPress = Long.MIN_VALUE;
    private long lastDodgeTick = Long.MIN_VALUE;
    private long evadeUntilTick = Long.MIN_VALUE;
    private long lastSkillTick = Long.MIN_VALUE;
    private boolean evaded;

    public void reset(@NotNull DodgeConfig config) {
        endurance = getMaxEndurance(config);
        clearInput();
    }

    public void adjust(double amount, DodgeConfig config) {
        endurance = Math.clamp(endurance + amount, 0.0, getMaxEndurance(config));
    }

    /** Makes endurance come back faster or slower, for example in a dungeon. 1 is normal. Lasts until it is changed or the player leaves. */
    public void setRecovery(double recovery) {
        this.recovery = Math.max(0, recovery);
    }

    /** Takes dodging away, for example from someone who lies on the ground. Lasts until it is changed or the player leaves. */
    public void setLocked(boolean locked) {
        this.locked = locked;
    }

    /**
     * Leaves room for only that many dodges, which still come back. What is stored beyond them is lost. Lasts until it
     * is lifted, the player leaves or the condition no longer holds. Replaces an earlier limit.
     */
    void limit(int dodges, @NotNull BooleanSupplier condition) {
        limit = Math.max(0, dodges);
        limited = condition;
    }

    /** The dodges that were taken away have to come back like spent ones. */
    void liftLimit() {
        limit = Integer.MAX_VALUE;
        limited = null;
    }

    private boolean isLimited() {
        if (limited != null && !limited.getAsBoolean()) {
            liftLimit();
        }
        return limited != null;
    }

    private double getMaxEndurance(DodgeConfig config) {
        return isLimited() ? Math.min(config.getMaxEndurance(), limit * config.getCost()) : config.getMaxEndurance();
    }

    /** How many dodges a rested player has right now. */
    public int getMaxDodges(@NotNull DodgeConfig config) {
        return (int) Math.floor(getMaxEndurance(config) / config.getCost() + 1e-9);
    }

    /** How many dodges are ready. */
    public int getDodges(@NotNull DodgeConfig config) {
        return (int) Math.floor(Math.min(endurance, getMaxEndurance(config)) / config.getCost() + 1e-9);
    }

    public void clearInput() {
        lastTap = null;
        lastPress = Long.MIN_VALUE;
        sneakPress = Long.MIN_VALUE;
        evadeUntilTick = Long.MIN_VALUE;
    }

    /** Called once per server tick. */
    public void tick(@NotNull DodgeConfig config) {
        endurance = Math.min(getMaxEndurance(config), endurance + config.getRegenPerSecond() * recovery / 20.0);
    }

    /**
     * Registers a press of the dodge key.
     * @return true if it completes a double tap; the tap is then consumed
     */
    boolean press(Tap tap, long nowMillis, @NotNull DodgeConfig config) {
        if (tap == lastTap && nowMillis - lastPress <= config.getDoubleTapMillis()) {
            lastTap = null;
            lastPress = Long.MIN_VALUE;
            return true;
        }
        lastTap = tap;
        lastPress = nowMillis;
        return false;
    }

    /**
     * Registers input for sneak plus a direction.
     * @return true once per press of sneak, if a direction is held or follows right after
     */
    boolean chord(Input previous, Input current, long nowMillis) {
        if (!current.isSneak()) {
            sneakPress = Long.MIN_VALUE;
            return false;
        }
        if (!previous.isSneak()) {
            sneakPress = nowMillis;
        }
        boolean direction = current.isLeft() != current.isRight() || current.isForward() != current.isBackward();
        if (!direction || sneakPress == Long.MIN_VALUE || nowMillis - sneakPress > CHORD_MILLIS) {
            return false;
        }
        sneakPress = Long.MIN_VALUE;
        return true;
    }

    public boolean canDodge(long tick, @NotNull DodgeConfig config) {
        return !locked && getDodges(config) > 0
                && (lastDodgeTick == Long.MIN_VALUE || tick - lastDodgeTick >= config.getCooldownTicks());
    }

    /** Spends endurance and opens the evade window. */
    public void dodge(long tick, @NotNull DodgeConfig config) {
        endurance = Math.max(0, Math.min(endurance, getMaxEndurance(config)) - config.getCost());
        lastDodgeTick = tick;
        evadeUntilTick = tick + config.getEvadeTicks();
        evaded = false;
    }

    /**
     * Opens the evade window for a skill, which costs no endurance. It is shorter, and skills in quick succession only
     * open it once.
     *
     * @param earned whether it opens in any case, for example after a kill
     */
    void evadeBySkill(long tick, boolean earned, @NotNull DodgeConfig config) {
        if (!earned && lastSkillTick != Long.MIN_VALUE && tick - lastSkillTick < config.getSkillGapTicks()) return;
        lastSkillTick = tick;
        if (isEvading(tick)) {
            evadeUntilTick = Math.max(evadeUntilTick, tick + config.getSkillEvadeTicks());
            return;
        }
        evadeUntilTick = tick + config.getSkillEvadeTicks();
        evaded = false;
    }

    /**
     * Notes that the current dodge avoided something.
     * @return true for the first thing it avoided
     */
    boolean evade() {
        boolean first = !evaded;
        evaded = true;
        return first;
    }

    public boolean isEvading(long tick) {
        return tick < evadeUntilTick;
    }

    public double getEndurance() {
        return endurance;
    }
}
