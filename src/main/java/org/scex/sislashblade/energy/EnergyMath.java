package org.scex.sislashblade.energy;

/** Internal port accounting. Authored with OpenAI Codex assistance.
 * Integer EU remains authoritative; durability is only its coarse projection.
 */
public final class EnergyMath {
    private EnergyMath() {}

    public static long clamp(long energy, long capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be positive");
        return Math.max(0, Math.min(energy, capacity));
    }

    public static int damage(long energy, long capacity, int durability) {
        if (durability <= 0) throw new IllegalArgumentException("durability must be positive");
        long missing = capacity - clamp(energy, capacity);
        return (int) ((missing * durability) / capacity);
    }

    public static long applyDamageDelta(long energy, int delta, long capacity, int durability) {
        if (durability <= 0) throw new IllegalArgumentException("durability must be positive");
        long magnitude = Math.abs((long) delta);
        long cost = (magnitude * capacity + durability - 1L) / durability;
        return clamp(delta >= 0 ? energy - cost : energy + cost, capacity);
    }

    public static long accepted(long energy, long offered, long capacity) {
        return Math.max(0, Math.min(Math.max(0, offered), capacity - clamp(energy, capacity)));
    }
}


