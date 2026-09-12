package org.scex.sislashblade.combat;

import java.util.UUID;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerLevel;

/** Launch-time blade identity shared by delayed effects. Resolves live inventory before cached references. */
public final class LaunchBlade {
    private String bladeId="";
    private Runnable sourceChanged=()->{};
    private boolean containerSource;
    private net.minecraft.world.item.ItemStack remember(net.minecraft.world.item.ItemStack stack) {containerSource=false;return sourceBlade=stack;}
    private net.minecraft.world.item.ItemStack sourceBlade=net.minecraft.world.item.ItemStack.EMPTY;
    public void capture(Entity owner) {
        if(owner==null || !bladeId.isEmpty() || owner.level().isClientSide || !(owner instanceof net.minecraft.world.entity.LivingEntity living)) return;
        var stack=living.getMainHandItem();
        if(!(stack.getItem() instanceof org.scex.sislashblade.ElectricBladeItem)) return;
        var component=org.scex.sislashblade.SISlashBlade.BLADE_ID.get();
        bladeId=stack.get(component);
        if(bladeId==null || bladeId.isEmpty()) {bladeId=UUID.randomUUID().toString();stack.set(component,bladeId);}
        sourceBlade=stack;
    }
    private boolean isSource(net.minecraft.world.item.ItemStack stack) {
        return !bladeId.isEmpty() && !stack.isEmpty() && stack.getItem() instanceof org.scex.sislashblade.ElectricBladeItem
            && bladeId.equals(stack.get(org.scex.sislashblade.SISlashBlade.BLADE_ID.get()));
    }
    public net.minecraft.world.item.ItemStack resolve(net.minecraft.world.entity.LivingEntity owner) {
        sourceChanged=()->{};
        // Keep the actual launch stack during flight; never charge a replacement main-hand blade.
        for(var stack:owner.getAllSlots()) if(isSource(stack)) return remember(stack);
        if(owner instanceof net.minecraft.world.entity.player.Player player)
            for(int i=0;i<player.getInventory().getContainerSize();i++) {
                var stack=player.getInventory().getItem(i);
                if(isSource(stack)) return remember(stack);
            }
        // A different player may pick up the launch blade while the effect is in flight.
        if(owner.level() instanceof ServerLevel server) for(var player:server.players()) {
            for(int i=0;i<player.getInventory().getContainerSize();i++) {
                var stack=player.getInventory().getItem(i);
                if(isSource(stack)) return remember(stack);
            }
        }
        // A loaded dropped blade may survive its projectile being saved and restored.
        if(owner.level() instanceof ServerLevel server) for(var entity:server.getAllEntities())
            if(entity instanceof net.minecraft.world.entity.item.ItemEntity item && isSource(item.getItem())) return remember(item.getItem());
        if(owner.level() instanceof ServerLevel server) {
            var match=LoadedBladeContainers.find(server,this::isSource);
            if(match!=null) {containerSource=true;sourceChanged=match.container()::setChanged;return sourceBlade=match.stack();}
        }
        return !containerSource && isSource(sourceBlade)?sourceBlade:net.minecraft.world.item.ItemStack.EMPTY;
    }
    public void hit(net.minecraft.world.entity.LivingEntity owner,net.minecraft.world.entity.LivingEntity target) {
        var stack=resolve(owner);
        if(!stack.isEmpty()) {stack.getItem().hurtEnemy(stack,target,owner);sourceChanged.run();}
    }
    public void save(net.minecraft.nbt.CompoundTag tag) {tag.putString("si_blade_id",bladeId);}
    public void load(net.minecraft.nbt.CompoundTag tag) {bladeId=tag.getString("si_blade_id");sourceBlade=net.minecraft.world.item.ItemStack.EMPTY;}
}
