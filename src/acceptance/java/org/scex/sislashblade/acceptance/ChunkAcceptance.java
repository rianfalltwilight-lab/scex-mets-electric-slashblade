package org.scex.sislashblade.acceptance;

import net.minecraft.server.MinecraftServer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.scex.sislashblade.*;
import org.scex.sislashblade.combat.*;
import java.nio.file.*;
import java.util.*;

final class ChunkAcceptance {
    private int ticks,phase,waiting;
    private UUID swordId,itemId,targetId;
    private ParticleSword restoredSword;
    private ItemEntity restoredItem;
    private String bladeId;
    private long energy;
    private boolean done;
    private org.scex.sislashblade.validation.RunEvidence evidence;
    private final BlockPos far=new BlockPos(16384,180,16384);
    void tick(MinecraftServer server){
        if(done)return;
        var world=server.overworld();
        try{
            if(evidence==null)evidence=org.scex.sislashblade.validation.RunEvidence.begin(server.getServerDirectory(),"chunk-server");
            var a=server.getPlayerList().getPlayerByName("SCEXProbeA");
            var b=server.getPlayerList().getPlayerByName("SCEXProbeB");
            if(a==null){if(++waiting>12000)throw new IllegalStateException("chunk test clients absent");return;}
            if(phase==0){
                if(ticks==0){
                    a.setGameMode(net.minecraft.world.level.GameType.CREATIVE);a.getAbilities().flying=true;a.onUpdateAbilities();a.getInventory().selected=0;
                    var stack=server.registryAccess().lookupOrThrow(mods.flammpfeil.slashblade.registry.slashblade.SlashBladeDefinition.REGISTRY_KEY)
                        .getOrThrow(net.minecraft.resources.ResourceKey.create(mods.flammpfeil.slashblade.registry.slashblade.SlashBladeDefinition.REGISTRY_KEY,SISlashBlade.id("legacy/fox_elf"))).value().getBlade(server.registryAccess());
                    ((ElectricBladeItem)stack.getItem()).setEnergy(stack,999991);
                    stack.set(SISlashBlade.BLADE_ID.get(),"network-9-"+a.getUUID());stack.set(SISlashBlade.EFFECT_COOLDOWN.get(),10);stack.set(SISlashBlade.EFFECT_ALTERNATE.get(),false);
                    // Deterministic durability callback: Unbreaking must not randomly cancel both charges.
                    stack.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS,net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
                    a.getInventory().setItem(0,stack);a.inventoryMenu.broadcastChanges();
                }
                if(++ticks<60)return;
                var original=a.getMainHandItem();
                if(!(original.getItem() instanceof ElectricBladeItem blade))throw new IllegalStateException("source blade absent");
                original.set(SISlashBlade.BLADE_ID.get(),UUID.randomUUID().toString());
                energy=blade.getEnergy(original);bladeId=original.get(SISlashBlade.BLADE_ID.get());
                world.getChunk(far);
                a.teleportTo(world,far.getX()+0.5,180,far.getZ()+0.5,Set.of(),0,0);
                var sword=new ParticleSword(RevolutionArts.SWORD.get(),world);sword.setOwner(a);sword.configure(a,100000,100000);sword.setDamage(2);
                sword.setPos(Vec3.atCenterOf(far));sword.setDeltaMovement(Vec3.ZERO);world.addFreshEntity(sword);swordId=sword.getUUID();
                a.getInventory().setItem(0,ItemStack.EMPTY);
                var item=new ItemEntity(world,far.getX()+0.5,182,far.getZ()+0.5,original);item.setNoGravity(true);item.setDeltaMovement(Vec3.ZERO);item.setPickUpDelay(32767);
                world.addFreshEntity(item);itemId=item.getUUID();
                a.getInventory().setItem(0,SISlashBlade.BLADES.get("trblade_first").get().getDefaultInstance());a.inventoryMenu.broadcastChanges();
                a.teleportTo(world,0.5,180,0.5,Set.of(),0,0);
                phase=1;ticks=0;
            }else if(phase==1){
                if(++ticks>2000)throw new IllegalStateException("far chunk did not unload");
                if(world.getChunkSource().getChunkNow(far.getX()>>4,far.getZ()>>4)!=null || world.getEntity(swordId)!=null || world.getEntity(itemId)!=null)return;
                world.setChunkForced(far.getX()>>4,far.getZ()>>4,true);world.getChunk(far);phase=2;ticks=0;
            }else if(phase==2){
                var sword=world.getEntity(swordId);var entity=world.getEntity(itemId);
                if(sword==null||entity==null){if(++ticks>100)throw new IllegalStateException("saved chunk entities did not reload");return;}
                if(!(sword instanceof ParticleSword restored)||!(entity instanceof ItemEntity item)||restored.getOwner()!=a)throw new IllegalStateException("reloaded projectile ownership");
                if(!bladeId.equals(item.getItem().get(SISlashBlade.BLADE_ID.get())))throw new IllegalStateException("reloaded dropped blade identity");
                restoredSword=restored;restoredItem=item;
                world.setChunkForced(far.getX()>>4,far.getZ()>>4,true);
                a.teleportTo(world,far.getX()+0.5,180,far.getZ()-4.5,Set.of(),0,0);
                phase=3;ticks=0;
            }else if(phase==3){
                if(++ticks<20)return;
                var target=EntityType.ZOMBIE.create(world);target.setNoAi(true);target.setNoGravity(true);target.setPos(Vec3.atCenterOf(far).add(0,0,0.6));
                if(!world.addFreshEntity(target))throw new IllegalStateException("target registration failed");
                targetId=target.getUUID();phase=4;ticks=0;
            }else if(phase==4){
                if(++ticks<3)return;
                var target=(net.minecraft.world.entity.LivingEntity)world.getEntity(targetId);
                var restored=restoredSword;var item=restoredItem;
                if(target==null)throw new IllegalStateException("new target not visible to entity lookup");
                restored.configure(target,0,100000);restored.setPos(target.position().add(0,1,-1.5));restored.setDeltaMovement(0,0,2);
                var replacement=(ElectricBladeItem)a.getMainHandItem().getItem();long replacementEnergy=replacement.getEnergy(a.getMainHandItem());
                a.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                restored.tick();
                if(!restored.isRemoved() || ((ElectricBladeItem)item.getItem().getItem()).getEnergy(item.getItem())>=energy || replacement.getEnergy(a.getMainHandItem())!=replacementEnergy)
                    throw new IllegalStateException("restored hit: removed="+restored.isRemoved()+", originalEU="+((ElectricBladeItem)item.getItem().getItem()).getEnergy(item.getItem())+", before="+energy+", replacementEU="+replacement.getEnergy(a.getMainHandItem())+", targetHealth="+target.getHealth()+", targetAllowed="+mods.flammpfeil.slashblade.util.TargetSelector.test.test(a,target));
                target.discard();item.discard();world.setChunkForced(far.getX()>>4,far.getZ()>>4,false);
                finish(server,Map.of("success",true,"actual_chunk_unload_reload",true,"projectile_owner_restored",true,"dropped_source_blade_reconnected",true,"replacement_blade_not_charged",true));
            }
        }catch(Throwable error){error.printStackTrace();finish(server,Map.of("success",false,"failure",error.toString()));}
    }
    private void finish(MinecraftServer server,Map<String,Object> result){
        done=true;
        result=new LinkedHashMap<>(result);
        if(evidence!=null)evidence.finish(result);
        server.overworld().setChunkForced(far.getX()>>4,far.getZ()>>4,false);
        try{Files.writeString(server.getServerDirectory().resolve("chunk-server.json"),new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(result));}catch(Exception e){e.printStackTrace();}
        server.halt(false);
    }
}
