package de.erethon.spellbook.spells.warrior.bladeweaver;

/**
 * Charges that come back one after the other, kept as the moment when all of them are back.
 *
 * @param rechargeMillis how long one charge takes
 */
public record StepCharges(int most, long rechargeMillis) {

    public StepCharges {
        most = Math.max(1, most);
        rechargeMillis = Math.max(1, rechargeMillis);
    }

    public int available(long fullAt, long now) {
        long missing = Math.max(0, fullAt - now);
        return (int) Math.max(0, most - (missing + rechargeMillis - 1) / rechargeMillis);
    }

    /** @return the new moment when all charges are back */
    public long spend(long fullAt, long now) {
        return Math.max(fullAt, now) + rechargeMillis;
    }

    /** How long until there is a charge, 0 if there is one. */
    public long untilNext(long fullAt, long now) {
        return Math.max(0, fullAt - now - (most - 1) * rechargeMillis);
    }
}
