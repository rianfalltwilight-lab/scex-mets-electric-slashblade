package org.scex.sislashblade.acceptance;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.GameRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import org.scex.sislashblade.*;
import java.nio.file.*;
import java.util.*;

final class PersistenceAcceptance {
    private int ticks=-1,waiting;
    private String original;
    private ItemEntity drop;
    private boolean done;
    private org.scex.sislashblade.validation.RunEvidence evidence;
    void tick(MinecraftServer server){
        if(done)return;
        try{
            if(evidence==null)evidence=org.scex.sislashblade.validation.RunEvidence.begin(server.getServerDirectory(),"persistence-server");
            var a=server.getPlayerList().getPlayerByName("SCEXProbeA");
            var b=server.getPlayerList().getPlayerByName("SCEXProbeB");
            if(ticks<0){
                if(a==null||b==null){if(++waiting>12000)throw new IllegalStateException("resume clients absent");return;}
                validate(a.getMainHandItem());validate(b.getMainHandItem());
                original=a.getMainHandItem().get(SISlashBlade.BLADE_ID.get());
                server.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(false,server);
                for(int x=-3;x<9;x++)for(int z=-3;z<4;z++)server.overworld().setBlockAndUpdate(new BlockPos(x,179,z),Blocks.QUARTZ_BLOCK.defaultBlockState());
                a.teleportTo(server.overworld(),0.5,180,0.5,Set.of(),0,0);
                b.teleportTo(server.overworld(),6.5,180,0.5,Set.of(),0,0);
                ticks=0;
            }
            if(a==null||b==null)throw new IllegalStateException("client lost during persistence sequence");
            if(ticks==20){
                a.setGameMode(GameType.SURVIVAL);
                a.hurt(a.damageSources().genericKill(),Float.MAX_VALUE);
                if(!a.isDeadOrDying())throw new IllegalStateException("real player death did not occur");
            }
            if(ticks==40){
                for(var entity:server.overworld().getAllEntities())if(entity instanceof ItemEntity item && original.equals(item.getItem().get(SISlashBlade.BLADE_ID.get())))drop=item;
                if(drop==null)throw new IllegalStateException("death did not produce original dropped blade");
                validate(drop.getItem());drop.setNoPickUpDelay();
            }
            if(ticks==60){
                if(a.isDeadOrDying())throw new IllegalStateException("client did not request respawn");
                if(!a.getMainHandItem().isEmpty())throw new IllegalStateException("death duplicated blade in inventory");
                a.teleportTo(server.overworld(),drop.getX(),drop.getY(),drop.getZ(),Set.of(),0,0);
                drop.playerTouch(a);
            }
            if(ticks==80){
                validate(a.getMainHandItem());
                if(!original.equals(a.getMainHandItem().get(SISlashBlade.BLADE_ID.get()))||!drop.isRemoved())throw new IllegalStateException("pickup identity or removal failed");
            }
            if(ticks++>=120){
                server.getPlayerList().saveAll();
                finish(server,Map.of("success",true,"server_restart_and_player_relogin",true,"actual_death_drop_respawn_pickup",true,"eu_and_custom_components_preserved",true));
            }
        }catch(Throwable error){error.printStackTrace();finish(server,Map.of("success",false,"failure",error.toString()));}
    }
    private void validate(ItemStack stack){
        if(stack.getItem()!=SISlashBlade.BLADES.get("fox_elf").get())throw new IllegalStateException("saved named blade missing");
        var blade=(ElectricBladeItem)stack.getItem();
        if(blade.getEnergy(stack)!=blade.getMaxEnergy()/2-9 || stack.getOrDefault(SISlashBlade.EFFECT_COOLDOWN.get(),0)!=10 || stack.getOrDefault(SISlashBlade.EFFECT_ALTERNATE.get(),true))throw new IllegalStateException("saved blade components changed");
    }
    private void finish(MinecraftServer server,Map<String,Object> result){
        done=true;
        result=new LinkedHashMap<>(result);
        if(evidence!=null)evidence.finish(result);
        try{Files.writeString(server.getServerDirectory().resolve("persistence-server.json"),new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(result));}catch(Exception e){e.printStackTrace();}
        server.halt(false);
    }
}
