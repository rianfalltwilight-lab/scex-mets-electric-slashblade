package org.scex.sislashblade.acceptance;

import com.google.gson.GsonBuilder;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import mods.flammpfeil.slashblade.registry.slashblade.SlashBladeDefinition;
import org.scex.sislashblade.*;
import org.scex.sislashblade.combat.LegacyDrive;
import java.nio.file.*;

/** Two real loopback clients; no simulated players or custom test transport. */
@Mod(value="si_slashblade_acceptance",dist=Dist.DEDICATED_SERVER)
public final class NetworkServerAcceptance {
    private int ticks,stage=-1,waitTicks;
    private boolean finished;
    private org.scex.sislashblade.validation.RunEvidence evidence;
    private int diagnosticTicks;
    private final ChunkAcceptance chunk=new ChunkAcceptance();
    private final PersistenceAcceptance persistence=new PersistenceAcceptance();
    private final InputScenario input=Boolean.getBoolean("scex.acceptance.input")?new InputScenario(true):null;
    public NetworkServerAcceptance(){NeoForge.EVENT_BUS.addListener(this::tick);}
    private void tick(ServerTickEvent.Post event){
        if(input!=null){tickInput(event.getServer());return;}
        if(Boolean.getBoolean("scex.acceptance.chunk")){chunk.tick(event.getServer());return;}
        if(++diagnosticTicks%20==0) for(var connection:event.getServer().getConnection().getConnections()) {
            var listener=connection.getPacketListener();
            if(listener instanceof net.minecraft.server.network.ServerConfigurationPacketListenerImpl)try {
                var field=listener.getClass().getDeclaredField("currentTask");field.setAccessible(true);
                var task=(net.minecraft.server.network.ConfigurationTask)field.get(listener);
                System.out.println("SCEX handshake task: "+(task==null?"none":task.type()));
            }catch(Exception e){e.printStackTrace();}
        }
        if(Boolean.getBoolean("scex.acceptance.resume")){persistence.tick(event.getServer());return;}
        if(finished)return;
        var server=event.getServer();
        try {
            if(evidence==null)evidence=org.scex.sislashblade.validation.RunEvidence.begin(server.getServerDirectory(),"network-server");
            var players=server.getPlayerList().getPlayers();
            if(stage<0 && players.size()!=2){if(++waitTicks>12000)throw new IllegalStateException("two clients did not connect");return;}
            if(stage<0){stage=0;ticks=0;}
            if(ticks%100==0 && stage<10){
                if(players.size()!=2)throw new IllegalStateException("client left before inventory sequence completed");
                var spec=BladeSpec.ALL.get(stage);int index=0;
                for(var player:players){
                    player.setGameMode(GameType.CREATIVE);player.getAbilities().flying=true;player.onUpdateAbilities();
                    player.teleportTo(server.overworld(),0.5+index++*3,180,0.5,java.util.Set.of(),0,0);
                    var stack=server.registryAccess().lookupOrThrow(SlashBladeDefinition.REGISTRY_KEY)
                        .getOrThrow(ResourceKey.create(SlashBladeDefinition.REGISTRY_KEY,SISlashBlade.id("legacy/"+spec.id()))).value().getBlade(server.registryAccess());
                    var blade=(ElectricBladeItem)stack.getItem();blade.setEnergy(stack,blade.getMaxEnergy()/2-stage);
                    stack.set(SISlashBlade.BLADE_ID.get(),"network-"+stage+"-"+player.getUUID());
                    stack.set(SISlashBlade.EFFECT_COOLDOWN.get(),stage+1);
                    stack.set(SISlashBlade.EFFECT_ALTERNATE.get(),stage%2==0);
                    player.getInventory().selected=0;player.getInventory().setItem(0,stack);player.inventoryMenu.broadcastChanges();
                    var drive=LegacyDrive.doSlash(player,90,80,Vec3.ZERO,false,0,0);
                    drive.setPos(player.position().add(0,2,3));
                }
                stage++;
            }
            if(++ticks>=1050){
                server.getPlayerList().saveAll();
                var result=new java.util.LinkedHashMap<String,Object>(java.util.Map.of("success",true,"stages",stage,"scope","Two-client inventory/equipment sequence sent; see both client reports for reception assertions"));
                evidence.finish(result);
                Files.writeString(server.getServerDirectory().resolve("network-server.json"),new GsonBuilder().setPrettyPrinting().create().toJson(result));
                finished=true;server.halt(false);
            }
        }catch(Throwable error){
            error.printStackTrace();finished=true;
            var result=new java.util.LinkedHashMap<String,Object>(java.util.Map.of("success",false,"failure",error.toString()));
            if(evidence!=null)evidence.finish(result);
            try{Files.writeString(server.getServerDirectory().resolve("network-server.json"),new GsonBuilder().create().toJson(result));}catch(Exception ignored){}
            server.halt(false);
        }
    }
    private void tickInput(net.minecraft.server.MinecraftServer server) {
        if(finished)return;
        try {
            if(evidence==null)evidence=org.scex.sislashblade.validation.RunEvidence.begin(server.getServerDirectory(),"network-server");
            input.tick(server);if(!input.done())return;
            var result=new java.util.LinkedHashMap<String,Object>(input.report());evidence.finish(result);
            Files.writeString(server.getServerDirectory().resolve("network-server.json"),new GsonBuilder().setPrettyPrinting().create().toJson(result));
        } catch(Throwable error) {
            error.printStackTrace();var result=new java.util.LinkedHashMap<String,Object>();result.put("success",false);result.put("failure",error.toString());
            if(evidence!=null)evidence.finish(result);
            try{Files.writeString(server.getServerDirectory().resolve("network-server.json"),new GsonBuilder().setPrettyPrinting().create().toJson(result));}catch(Exception writing){writing.printStackTrace();}
        }
        finished=true;server.halt(false);
    }
}
