package org.scex.sislashblade.energy;

/** Executable without a running game; behavioral accounting regression checks. */
public final class EnergyMathContract {
    public static void main(String[] args) {
        long capacity = 100_000_000L;
        long energy = 0;
        for (int i = 0; i < 10000; i++) {
            long accepted = EnergyMath.accepted(energy, 1, capacity);
            energy += accepted;
            int projected=EnergyMath.damage(energy, capacity, 1280);
            check(projected==1279,"sub-durability EU packets must keep their exact projection");
            check(EnergyMath.applyDamageDelta(energy,0,capacity,1280)==energy,"unchanged durability must preserve exact EU");
        }
        check(energy == 10000, "small charging packets must survive durability rounding");
        check(EnergyMath.accepted(capacity - 3, 100, capacity) == 3, "no overcharge");
        check(EnergyMath.accepted(0, -1, capacity) == 0, "negative input rejected");
        check(EnergyMath.applyDamageDelta(capacity, 1280, capacity, 1280) == 0, "full wear drains charge");
        check(EnergyMath.applyDamageDelta(0, -1280, capacity, 1280) == capacity, "full repair restores charge");
        check(EnergyMath.damage(0, capacity, 1280) == 1280, "empty projects to full wear");
        check(EnergyMath.damage(capacity, capacity, 1280) == 0, "full projects to no wear");
        long quantum=(capacity+1279)/1280;
        check(EnergyMath.damage(quantum-1,capacity,1280)==1279,"below first durability quantum");
        check(EnergyMath.damage(quantum,capacity,1280)==1279,"exact first durability quantum projection");
        check(EnergyMath.damage(quantum+1,capacity,1280)==1278,"past first durability quantum projection");
        check(EnergyMath.applyDamageDelta(quantum,1,capacity,1280)==0,"one wear consumes one rounded quantum");
        check(EnergyMath.applyDamageDelta(0,-1,capacity,1280)==quantum,"one repair restores one rounded quantum");
        randomizedAccounting();
        System.out.println("Energy accounting contracts passed");
    }

    private static void randomizedAccounting() {
        long[] capacities={30000,1000000,5000000,5000000,100000000,100000000,50000,50000,2000000,2000000};
        int[] maxima={141,512,640,451,1280,1280,160,160,540,540};
        var random=new java.util.Random(0x51B1ADE);
        for(int blade=0;blade<capacities.length;blade++) {
            long capacity=capacities[blade],energy=0;
            int maximum=maxima[blade];
            for(int step=0;step<1000;step++) {
                if(step%7==0) {
                    maximum=switch(step%4) {case 0 -> 1;case 1 -> Integer.MAX_VALUE;case 2 -> 100;default -> maxima[blade]+17;};
                    int projection=EnergyMath.damage(energy,capacity,maximum);
                    check(projection>=0 && projection<=maximum,"projection escaped the new maximum");
                    check(EnergyMath.applyDamageDelta(energy,0,capacity,maximum)==energy,"projection scale change created EU");
                }
                long offered=step%11==0?Long.MAX_VALUE:random.nextInt(10000)-100;
                long expectedAccepted=Math.min(Math.max(0,offered),capacity-energy);
                long accepted=EnergyMath.accepted(energy,offered,capacity);
                check(accepted==expectedAccepted,"randomized charging did not conserve offered EU");
                energy+=accepted;
                int delta=step%13==0?Integer.MAX_VALUE:random.nextInt(61)-30;
                var numerator=java.math.BigInteger.valueOf(Math.abs((long)delta))
                    .multiply(java.math.BigInteger.valueOf(capacity)).add(java.math.BigInteger.valueOf(maximum-1L));
                long cost=numerator.divide(java.math.BigInteger.valueOf(maximum)).longValueExact();
                long expected=Math.max(0,Math.min(capacity,delta>=0?energy-cost:energy+cost));
                energy=EnergyMath.applyDamageDelta(energy,delta,capacity,maximum);
                check(energy==expected && energy>=0 && energy<=capacity,"randomized wear/repair lost rounded integer accounting");
            }
        }
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
