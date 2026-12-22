package org.scex.sislashblade.contracts;

import com.miophas.singularity_iteration.common.item.armor.mio_icif_items_armors;
import com.miophas.singularity_iteration.core.api.item.IBatteryItem;
import com.miophas.singularity_iteration.core.api.item.IEnergyPackItem;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.entity.BladeStandEntity;
import mods.flammpfeil.slashblade.registry.SlashBladeItems;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.capabilities.Capabilities;
import org.scex.sislashblade.BladeSpec;
import org.scex.sislashblade.ElectricBladeItem;
import org.scex.sislashblade.SISlashBlade;

/** Real SI armor and SlashBlade stand entry points; no claim of rendered client acceptance. */
public final class EnergyInteractionContracts {
    private EnergyInteractionContracts() {}

    public static void run(ServerLevel world,Map<String,Object> results) {
        var owner=new FakePlayer(world,new GameProfile(UUID.randomUUID(),"SIEnergyInteract"));
        owner.setGameMode(GameType.SURVIVAL);
        owner.setPos(world.getSharedSpawnPos().getCenter().add(0,70,0));
        owner.getFoodData().setFoodLevel(0);
        var armor=mio_icif_items_armors.ARMOR_ENERGYPACK.get().getDefaultInstance();
        check(armor.getItem() instanceof IEnergyPackItem && armor.getItem() instanceof IBatteryItem,
            "SI energy-pack fixture is not a real battery armor");
        var battery=(IBatteryItem)armor.getItem();
        var charged=new ArrayList<String>();
        var displayed=new ArrayList<String>();
        try {
            projectionAndFeContracts(world,results);
            pendingMutationContracts(world,results);
            owner.setItemSlot(EquipmentSlot.CHEST,armor);
            for(var spec:BladeSpec.ALL) {
                var stack=SISlashBlade.BLADES.get(spec.id()).get().getDefaultInstance();
                var blade=(ElectricBladeItem)stack.getItem();
                blade.setEnergy(stack,0);
                battery.setEnergy(armor,0);
                owner.setItemSlot(EquipmentSlot.MAINHAND,stack);
                blade.inventoryTick(stack,world,owner,0,true);
                owner.startUsingItem(InteractionHand.MAIN_HAND);
                check(owner.isUsingItem(),"energy fixture did not begin item use: "+spec.id());
                for(int tick=0;tick<20;tick++) {
                    // SI 0.1.7.14 armor filling is bounded by available EU and free capacity,
                    // not the machine charge-rate policy. Supply a fresh, measured budget.
                    long budget=1L+tick*31L;
                    battery.setEnergy(armor,budget);
                    check(battery.getEnergy(armor)==budget,"energy-pack budget setup: "+spec.id());
                    var before=stack.copy();
                    long stored=blade.getEnergy(stack),available=battery.getEnergy(armor);
                    long expected=Math.min(available,blade.getMaxEnergy()-stored);
                    blade.inventoryTick(stack,world,owner,0,true);
                    long received=blade.getEnergy(stack)-stored;
                    long donated=available-battery.getEnergy(armor);
                    check(received==expected && received>0 && donated==received,
                        "armor charge conservation/budget: "+spec.id()+" / "+tick);
                    check(blade.getEnergy(stack)+battery.getEnergy(armor)==stored+available,
                        "armor charge minted or lost EU: "+spec.id());
                    check(!blade.shouldCauseReequipAnimation(before,stack,false),
                        "armor charging caused re-equip: "+spec.id());
                    check(!blade.shouldCauseBlockBreakReset(before,stack),
                        "armor charging reset mining: "+spec.id());
                    check(blade.canContinueUsing(before,stack) && owner.isUsingItem()
                            && owner.getUseItem()==stack,
                        "armor charging interrupted ongoing item use: "+spec.id());
                }
                owner.stopUsingItem();
                var savedBlade=stack.save(world.registryAccess());
                var savedArmor=armor.save(world.registryAccess());
                for(int tick=0;tick<20;tick++) blade.inventoryTick(stack,world,owner,0,true);
                check(savedBlade.equals(stack.save(world.registryAccess()))
                        && savedArmor.equals(armor.save(world.registryAccess())),
                    "unchanged inventory ticks rewrote persistent blade/armor state: "+spec.id());

                blade.setEnergy(stack,blade.getMaxEnergy()-7);
                battery.setEnergy(armor,100);
                blade.inventoryTick(stack,world,owner,0,true);
                check(blade.getEnergy(stack)==blade.getMaxEnergy() && battery.getEnergy(armor)==93,
                    "armor charge exceeded blade remaining capacity: "+spec.id());
                savedBlade=stack.save(world.registryAccess());savedArmor=armor.save(world.registryAccess());
                for(int tick=0;tick<20;tick++) blade.inventoryTick(stack,world,owner,0,true);
                check(savedBlade.equals(stack.save(world.registryAccess()))
                        && savedArmor.equals(armor.save(world.registryAccess())),
                    "full blade kept draining armor or changing state: "+spec.id());
                check(blade.shouldCauseReequipAnimation(stack,stack.copy(),true),
                    "slot change did not cause re-equip: "+spec.id());
                String otherId=spec.id().equals("trblade_first")?"hyperblade_second":"trblade_first";
                var replacement=SISlashBlade.BLADES.get(otherId).get().getDefaultInstance();
                check(blade.shouldCauseReequipAnimation(stack,replacement,false)
                        && !blade.canContinueUsing(stack,replacement),
                    "different blade did not reset held item: "+spec.id());
                var remodeled=stack.copy();
                BladeStateAccess.of(remodeled).orElseThrow().setModel(SISlashBlade.id("model/contracts/changed.obj"));
                check(blade.shouldCauseReequipAnimation(stack,remodeled,false),
                    "model change did not cause re-equip: "+spec.id());
                var renamed=stack.copy();renamed.set(DataComponents.CUSTOM_NAME,Component.literal("更换铭文"));
                check(blade.shouldCauseReequipAnimation(stack,renamed,false),
                    "name change did not cause re-equip: "+spec.id());
                charged.add(spec.id());
            }
            results.put("armor_inventory_charge_conservation_and_capacity",charged);
            results.put("held_charge_reequip_and_continued_use",true);
            results.put("unchanged_and_full_inventory_serialization_stable",true);

            owner.setItemSlot(EquipmentSlot.CHEST,ItemStack.EMPTY);
            for(var spec:BladeSpec.ALL) {
                standRoundTrip(world,owner,spec);
                displayed.add(spec.id());
            }
            results.put("blade_stand_interaction_and_entity_save_roundtrip",displayed);
        } finally {
            owner.stopUsingItem();owner.getInventory().clearContent();owner.discard();
        }
    }

    private static void projectionAndFeContracts(ServerLevel world,Map<String,Object> results) {
        var projected=new ArrayList<String>();
        var feCharged=new ArrayList<String>();
        for(var spec:BladeSpec.ALL) {
            var stack=SISlashBlade.BLADES.get(spec.id()).get().getDefaultInstance();
            var blade=(ElectricBladeItem)stack.getItem();
            long capacity=blade.getMaxEnergy();
            for(long initial:List.of(0L,1L,capacity/2,capacity)) {
                for(int maximum:List.of(1,100,spec.durability()+17,Integer.MAX_VALUE)) {
                    stack.set(DataComponents.MAX_DAMAGE,spec.durability());blade.setEnergy(stack,initial);
                    stack.set(DataComponents.MAX_DAMAGE,maximum);
                    var pending=stack.save(world.registryAccess());
                    check(blade.getEnergy(stack)==initial && pending.equals(stack.save(world.registryAccess())),
                        "maximum-only change minted/lost EU or getter wrote state: "+spec.id()+" / "+maximum);
                    blade.reconcile(stack);
                    check(blade.getEnergy(stack)==initial,"maximum-only reconciliation changed EU: "+spec.id());
                    var reconciled=stack.save(world.registryAccess());blade.reconcile(stack);
                    check(reconciled.equals(stack.save(world.registryAccess())),"maximum-only reconciliation was not idempotent");
                    if(initial==0) check(BladeStateAccess.of(stack).orElseThrow().isBroken(),"maximum reduction cleared empty Broken state");
                }
            }
            // A true raw durability repair combined with a maximum change still restores EU,
            // using the new maximum exactly once; only the scale change is ignored.
            stack.set(DataComponents.MAX_DAMAGE,spec.durability());blade.setEnergy(stack,0);
            int raw=stack.getOrDefault(DataComponents.DAMAGE,0);
            int maximum=100,repair=3;
            stack.set(DataComponents.MAX_DAMAGE,maximum);stack.set(DataComponents.DAMAGE,raw-repair);
            long expected=Math.min(capacity,((long)repair*capacity+maximum-1L)/maximum);
            var pending=stack.save(world.registryAccess());
            check(blade.getEnergy(stack)==expected && pending.equals(stack.save(world.registryAccess())),
                "raw repair with maximum change used clamped DAMAGE or wrote during read: "+spec.id());
            blade.reconcile(stack);check(blade.getEnergy(stack)==expected,"combined maximum/repair settled wrong EU");
            var settled=stack.save(world.registryAccess());blade.reconcile(stack);
            check(settled.equals(stack.save(world.registryAccess())),"combined maximum/repair settled twice");
            projected.add(spec.id());

            stack.set(DataComponents.MAX_DAMAGE,spec.durability());blade.setEnergy(stack,0);
            var fe=stack.getCapability(Capabilities.EnergyStorage.ITEM);
            check(fe!=null && fe.canReceive() && !fe.canExtract(),"SI automatic FE capability missing or export enabled: "+spec.id());
            for(int packet:List.of(1,2,3,4,5,6,7,8,Integer.MAX_VALUE)) {
                blade.setEnergy(stack,0);
                int accepted=(int)(Math.min(Math.min((long)packet/4,blade.getChargeRate(stack)),capacity)*4);
                var before=stack.save(world.registryAccess());
                check(fe.receiveEnergy(packet,true)==accepted && before.equals(stack.save(world.registryAccess())),
                    "FE simulation mutated state or returned wrong accepted amount: "+spec.id()+" / "+packet);
                check(fe.receiveEnergy(packet,false)==accepted && blade.getEnergy(stack)==accepted/4L,
                    "FE small/nondivisible/rate-limited packet violated 1 EU = 4 FE: "+spec.id()+" / "+packet);
                check(fe.getEnergyStored()==accepted,"FE reported energy does not match exact stored EU");
                var charged=stack.save(world.registryAccess());
                check(fe.extractEnergy(Integer.MAX_VALUE,true)==0 && fe.extractEnergy(Integer.MAX_VALUE,false)==0
                    && charged.equals(stack.save(world.registryAccess())),"electric blade exported FE");
            }
            blade.setEnergy(stack,capacity-1);
            var nearFull=stack.save(world.registryAccess());
            check(fe.receiveEnergy(Integer.MAX_VALUE,true)==4 && nearFull.equals(stack.save(world.registryAccess())),
                "near-full FE simulation lost remaining capacity or mutated state");
            check(fe.receiveEnergy(Integer.MAX_VALUE,false)==4 && blade.getEnergy(stack)==capacity,
                "near-full FE receipt exceeded one EU");
            var full=stack.save(world.registryAccess());
            check(fe.receiveEnergy(4,false)==0 && full.equals(stack.save(world.registryAccess())),"full FE receipt rewrote state");
            check(fe.getMaxEnergyStored()==capacity*4L,"FE capacity conversion changed");
            feCharged.add(spec.id());
        }
        results.put("maximum_damage_changes_preserve_exact_eu",projected);
        results.put("si_fe_small_packets_simulation_capacity_no_export",feCharged);
    }

    private static void pendingMutationContracts(ServerLevel world,Map<String,Object> results) {
        var checked=new ArrayList<String>();
        for(var spec:BladeSpec.ALL) {
            var stack=SISlashBlade.BLADES.get(spec.id()).get().getDefaultInstance();
            var blade=(ElectricBladeItem)stack.getItem();
            var state=BladeStateAccess.of(stack).orElseThrow();
            blade.setEnergy(stack,1);
            check(!state.isBroken(),"last-energy fixture unexpectedly broken");
            stack.set(DataComponents.DAMAGE,stack.getOrDefault(DataComponents.DAMAGE,0)+1);
            check(blade.getEnergy(stack)==0 && !state.isBroken(),"read committed pending exhaustion state");
            check(blade.addEnergy(stack,1)==1 && blade.getEnergy(stack)==1 && state.isBroken(),
                "charging below the recovery quantum erased pending exhaustion: "+spec.id());

            blade.setEnergy(stack,0);
            stack.set(DataComponents.DAMAGE,stack.getOrDefault(DataComponents.DAMAGE,0)-1);
            long recovery=blade.recoveryEnergy(stack);
            check(blade.getEnergy(stack)==recovery && state.isBroken(),"read committed pending repair state");
            check(blade.extractEnergy(stack,recovery-1)==recovery-1 && blade.getEnergy(stack)==1 && !state.isBroken(),
                "extraction reordered the approved repair/recovery transition: "+spec.id());
            var unchanged=stack.save(world.registryAccess());
            check(!blade.spend(stack,2) && !blade.spend(stack,-1) && unchanged.equals(stack.save(world.registryAccess())),
                "failed exact spend consumed EU or changed reconciled state");

            blade.setEnergy(stack,spec.capacity()/3);
            stack.remove(SISlashBlade.PROJECTED_DAMAGE.get());
            var withoutProjection=stack.save(world.registryAccess());
            check(blade.getEnergy(stack)==spec.capacity()/3 && withoutProjection.equals(stack.save(world.registryAccess())),
                "missing projection marker changed precise saved EU or wrote during read");
            blade.reconcile(stack);
            check(blade.getEnergy(stack)==spec.capacity()/3 && stack.has(SISlashBlade.PROJECTED_DAMAGE.get()),
                "missing projection marker normalization changed stored EU");
            checked.add(spec.id());
        }
        results.put("pending_energy_mutations_preserve_recovery_order_and_saved_eu",checked);
    }

    private static void standRoundTrip(ServerLevel world,FakePlayer owner,BladeSpec spec) {
        var stack=SISlashBlade.BLADES.get(spec.id()).get().getDefaultInstance();
        var blade=(ElectricBladeItem)stack.getItem();
        var state=BladeStateAccess.of(stack).orElseThrow();
        state.setKillCount(12345);state.setProudSoulCount(67890);state.setRefine(37);
        state.setSlashArtsKey(ResourceLocation.parse("slashblade:judgement_cut"));
        stack.set(DataComponents.CUSTOM_NAME,Component.literal("刀挂架能源与养成回归"));
        stack.enchant(world.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
            .getOrThrow(Enchantments.UNBREAKING),13);
        blade.setEnergy(stack,12345);
        var expected=stack.copy();
        var stand=BladeStandEntity.createInstanceFromPos(world,owner.blockPosition(),Direction.NORTH,
            SlashBladeItems.BLADESTAND_1.get());
        BladeStandEntity restored=null;
        try {
            owner.setItemSlot(EquipmentSlot.MAINHAND,stack);
            check(stand.interact(owner,InteractionHand.MAIN_HAND).consumesAction(),
                "stand rejected insertion: "+spec.id());
            check(owner.getMainHandItem().isEmpty() && ItemStack.matches(expected,stand.getItem()),
                "stand insertion did not preserve exactly one blade: "+spec.id());
            var saved=new CompoundTag();
            check(stand.save(saved),"stand entity save failed: "+spec.id());
            var loaded=EntityType.loadEntityRecursive(saved,world,entity->entity);
            check(loaded instanceof BladeStandEntity,"stand entity reload failed: "+spec.id());
            restored=(BladeStandEntity)loaded;
            check(ItemStack.matches(expected,restored.getItem()),"stand entity save lost components: "+spec.id());
            check(restored.interact(owner,InteractionHand.MAIN_HAND).consumesAction(),
                "stand rejected retrieval: "+spec.id());
            var retrieved=owner.getMainHandItem();
            check(restored.getItem().isEmpty() && retrieved.getCount()==1
                    && expected.save(world.registryAccess()).equals(retrieved.save(world.registryAccess())),
                "stand roundtrip lost/duplicated blade energy, progression, name, enchantments or SA: "+spec.id());
            check(blade.getEnergy(retrieved)==12345,"stand roundtrip changed absolute EU: "+spec.id());
        } finally {
            stand.setItem(ItemStack.EMPTY,false);stand.discard();
            if(restored!=null) {restored.setItem(ItemStack.EMPTY,false);restored.discard();}
            owner.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        }
    }

    private static void check(boolean value,String message) {
        if(!value) throw new AssertionError(message);
    }
}
