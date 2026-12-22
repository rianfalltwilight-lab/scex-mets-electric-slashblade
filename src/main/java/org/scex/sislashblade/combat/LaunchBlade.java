package org.scex.sislashblade.combat;

import java.util.UUID;
import java.util.function.Supplier;
import java.util.function.Consumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;

/** Resolve the actual launch blade, including loaded display stands, without retaining detached stacks. */
public final class LaunchBlade {
    private String bladeId="";
    private Supplier<ItemStack> cachedSource=()->ItemStack.EMPTY;
    private Consumer<ItemStack> sourceChanged=stack->{};
    private long lastFailedSearch=Long.MIN_VALUE;
    public void capture(Entity owner) {
        if(owner==null || !bladeId.isEmpty() || owner.level().isClientSide || !(owner instanceof LivingEntity living))return;
        captureStack(living.getMainHandItem());
    }
    void captureStack(ItemStack stack) {
        if(!bladeId.isEmpty() || !(stack.getItem() instanceof org.scex.sislashblade.ElectricBladeItem))return;
        var component=org.scex.sislashblade.SISlashBlade.BLADE_ID.get();
        bladeId=stack.get(component);
        if(bladeId==null || bladeId.isEmpty()) {bladeId=UUID.randomUUID().toString();stack.set(component,bladeId);}
    }
    private boolean isSource(ItemStack stack) {
        return !bladeId.isEmpty() && !stack.isEmpty() && stack.getItem() instanceof org.scex.sislashblade.ElectricBladeItem
            && bladeId.equals(stack.get(org.scex.sislashblade.SISlashBlade.BLADE_ID.get()));
    }
    private ItemStack remember(Supplier<ItemStack> source,Consumer<ItemStack> changed) {
        cachedSource=source;sourceChanged=changed;lastFailedSearch=Long.MIN_VALUE;return source.get();
    }
    public ItemStack resolve(LivingEntity owner) {
        CombatMetrics.count(CombatMetrics.Counter.SOURCE_RESOLVES);
        for(var slot:net.minecraft.world.entity.EquipmentSlot.values()) {
            CombatMetrics.count(CombatMetrics.Counter.SOURCE_SLOT_READS);
            if(isSource(owner.getItemBySlot(slot)))
                return remember(()->owner.isRemoved()?ItemStack.EMPTY:owner.getItemBySlot(slot),stack->{});
        }
        if(owner instanceof net.minecraft.world.entity.player.Player player)
            for(int i=0;i<player.getInventory().getContainerSize();i++) {
                CombatMetrics.count(CombatMetrics.Counter.SOURCE_SLOT_READS);
                final int slot=i;
                if(isSource(player.getInventory().getItem(slot)))
                    return remember(()->player.isRemoved()?ItemStack.EMPTY:player.getInventory().getItem(slot),stack->player.getInventory().setChanged());
            }
        var cached=cachedSource.get();
        if(isSource(cached)) {CombatMetrics.count(CombatMetrics.Counter.SOURCE_CACHE_HITS);return cached;}
        sourceChanged=stack->{};
        long now=owner.level().getGameTime();
        if(lastFailedSearch!=Long.MIN_VALUE && now-lastFailedSearch<5)return ItemStack.EMPTY;
        if(owner.level() instanceof ServerLevel server) {
            CombatMetrics.count(CombatMetrics.Counter.SOURCE_GLOBAL_SEARCHES);
            for(var player:server.players())for(int i=0;i<player.getInventory().getContainerSize();i++) {
                CombatMetrics.count(CombatMetrics.Counter.SOURCE_SLOT_READS);
                final int slot=i;
                if(isSource(player.getInventory().getItem(slot)))
                    return remember(()->player.isRemoved() || player.level()!=server?ItemStack.EMPTY:player.getInventory().getItem(slot),
                        stack->player.getInventory().setChanged());
            }
            for(var entity:server.getAllEntities()) {
                CombatMetrics.count(CombatMetrics.Counter.SOURCE_ENTITY_VISITS);
                if(entity instanceof net.minecraft.world.entity.item.ItemEntity item && isSource(item.getItem()))
                    return remember(()->item.isRemoved() || server.getEntity(item.getUUID())!=item?ItemStack.EMPTY:item.getItem(),
                        stack->item.setItem(stack.copy()));
                if(entity instanceof mods.flammpfeil.slashblade.entity.BladeStandEntity stand && isSource(stand.getItem()))
                    return remember(()->stand.isRemoved() || server.getEntity(stand.getUUID())!=stand?ItemStack.EMPTY:stand.getItem(),
                        stack->stand.setItem(stack.copy(),false));
            }
            var match=LoadedBladeContainers.find(server,this::isSource);
            if(match!=null) {
                var block=match.container();int slot=match.slot();
                return remember(()->block.isRemoved() || !server.hasChunkAt(block.getBlockPos())?ItemStack.EMPTY:
                    ((net.minecraft.world.Container)block).getItem(slot),stack->block.setChanged());
            }
        }
        cachedSource=()->ItemStack.EMPTY;lastFailedSearch=now;
        return ItemStack.EMPTY;
    }
    public void hit(LivingEntity owner,LivingEntity target) {
        var stack=resolve(owner);
        if(!stack.isEmpty()) {
            CombatTargets.derivedHit(()->stack.getItem().hurtEnemy(stack,target,owner));
            sourceChanged.accept(stack);
        }
    }
    public void save(net.minecraft.nbt.CompoundTag tag) {tag.putString("si_blade_id",bladeId);}
    public void load(net.minecraft.nbt.CompoundTag tag) {
        bladeId=tag.getString("si_blade_id");cachedSource=()->ItemStack.EMPTY;sourceChanged=stack->{};lastFailedSearch=Long.MIN_VALUE;
    }
}
