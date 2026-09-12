package org.scex.sislashblade.energy;

/** Executable without a running game; behavioral accounting regression checks. */
public final class EnergyMathContract {
    public static void main(String[] args) {
        long capacity = 100_000_000L;
        long energy = 0;
        for (int i = 0; i < 10000; i++) {
            long accepted = EnergyMath.accepted(energy, 1, capacity);
            energy += accepted;
            EnergyMath.damage(energy, capacity, 1280);
        }
        check(energy == 10000, "small charging packets must survive durability rounding");
        check(EnergyMath.accepted(capacity - 3, 100, capacity) == 3, "no overcharge");
        check(EnergyMath.accepted(0, -1, capacity) == 0, "negative input rejected");
        check(EnergyMath.applyDamageDelta(capacity, 1280, capacity, 1280) == 0, "full wear drains charge");
        check(EnergyMath.applyDamageDelta(0, -1280, capacity, 1280) == capacity, "full repair restores charge");
        check(EnergyMath.damage(0, capacity, 1280) == 1280, "empty projects to full wear");
        check(EnergyMath.damage(capacity, capacity, 1280) == 0, "full projects to no wear");
        System.out.println("Energy accounting contracts passed");
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
