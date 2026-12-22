package org.scex.sislashblade.energy;

import com.miophas.singularity_iteration.core.api.capability.IMioIcifCapabilities;
import net.minecraft.world.item.ItemStack;
import org.scex.sislashblade.ElectricBladeItem;

public final class BladeElectricCapability implements IMioIcifCapabilities.ICapabilityElectricItem {
    private final ElectricBladeItem blade;
    public BladeElectricCapability(ElectricBladeItem blade) { this.blade=blade; }
    @Override public long getMaxCharge(ItemStack stack) { return blade.getMaxEnergy(); }
    @Override public long getTransferLimit(ItemStack stack) { return blade.getChargeRate(stack); }
    @Override public int getTier(ItemStack stack) { return blade.getToolTier(); }
    @Override public boolean canProvideEnergy(ItemStack stack) { return false; }
    @Override public long charge(ItemStack stack,long amount,int tier,boolean ignoreTransferLimit,boolean simulate) {
        if(tier>getTier(stack) || amount<=0) return 0;
        long offered=ignoreTransferLimit?amount:Math.min(amount,getTransferLimit(stack));
        long accepted=EnergyMath.accepted(blade.getEnergy(stack),offered,getMaxCharge(stack));
        return simulate?accepted:blade.addEnergy(stack,accepted);
    }
    @Override public long discharge(ItemStack stack,long amount,int tier,boolean ignoreTransferLimit,boolean externally,boolean simulate) {
        if(externally || amount<=0) return 0;
        long requested=ignoreTransferLimit?amount:Math.min(amount,getTransferLimit(stack));
        long extracted=Math.min(requested,blade.getEnergy(stack));
        return simulate?extracted:blade.extractEnergy(stack,extracted);
    }
}


