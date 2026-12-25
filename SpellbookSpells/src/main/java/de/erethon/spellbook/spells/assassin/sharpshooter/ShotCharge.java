package de.erethon.spellbook.spells.assassin.sharpshooter;

/** How strong an aimed shot is. It starts as strong as a quick shot and climbs evenly. */
public record ShotCharge(int fullTicks, double quickPower, double fullPower) {

    public ShotCharge {
        fullTicks = Math.max(1, fullTicks);
    }

    /** From 0 to 1. */
    public double share(int ticks) {
        return Math.clamp(ticks / (double) fullTicks, 0, 1);
    }

    public double power(int ticks) {
        return quickPower + (fullPower - quickPower) * share(ticks);
    }

    public boolean isFull(int ticks) {
        return ticks >= fullTicks;
    }
}
