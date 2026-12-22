package org.scex.sislashblade.acceptance;

import com.google.gson.GsonBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.scex.sislashblade.*;
import org.scex.sislashblade.combat.LegacyDrive;
import java.nio.file.*;
import java.util.*;

final class NetworkClientAcceptance {
    private static final Set<String> own=new TreeSet<>(),remote=new TreeSet<>();
    private static boolean connected,finished,driveSeen;
    private static int ticks,retries;
    private static boolean deathSeen,respawnSent;
    private static org.scex.sislashblade.validation.RunEvidence evidence;
    static void tick(Minecraft mc){
        if(finished)return;
        try{
            if(evidence==null)evidence=org.scex.sislashblade.validation.RunEvidence.begin(mc.gameDirectory.toPath(),Boolean.getBoolean("scex.acceptance.chunk")?"chunk-client":Boolean.getBoolean("scex.acceptance.resume")?"persistence-client":"network-client");
            if(mc.player!=null && mc.level!=null){
                connected=true;mc.options.pauseOnLostFocus=false;
                if(mc.player.isDeadOrDying()){
                    deathSeen=true;if(!respawnSent){mc.player.respawn();respawnSent=true;}return;
                }
                respawnSent=false;
                validate(mc.player.getMainHandItem(),own);
                for(var player:mc.level.players())if(player!=mc.player)validate(player.getMainHandItem(),remote);
                for(var entity:mc.level.entitiesForRendering())if(entity instanceof LegacyDrive drive && drive.getOwner()!=null)driveSeen=true;
                if(!own.isEmpty() && ++ticks>3000)throw new IllegalStateException("dedicated server did not finish");
            }else if(connected){
                boolean chunk=Boolean.getBoolean("scex.acceptance.chunk"),resume=Boolean.getBoolean("scex.acceptance.resume");
                int expected=chunk || resume?1:10;
                if(own.size()!=expected || (!chunk && remote.size()!=expected) || (!chunk && !resume && !driveSeen))
                    throw new IllegalStateException("incomplete sync: own="+own.size()+", remote="+remote.size()+", drive="+driveSeen);
                finish(mc,null);
            }
        }catch(Throwable error){finish(mc,error);}
    }
    static void frame(Minecraft mc){
        if(finished)return;
        if(mc.screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen){
            if(mc.getOverlay()!=null)return;
            if(!connected && retries++<2){
                net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new net.minecraft.client.gui.screens.TitleScreen(),mc,
                    net.minecraft.client.multiplayer.resolver.ServerAddress.parseString("127.0.0.1:25690"),
                    new net.minecraft.client.multiplayer.ServerData("SCEX isolated acceptance","127.0.0.1:25690",net.minecraft.client.multiplayer.ServerData.Type.OTHER),false,null);
                return;
            }
            if(connected){tick(mc);return;}
            net.minecraft.client.Screenshot.grab(mc.gameDirectory,"network-disconnect.png",mc.getMainRenderTarget(),message->{});
            finish(mc,new IllegalStateException("Disconnected before world entry: "+mc.screen.getTitle().getString()));
        }
    }
    private static void validate(ItemStack stack,Set<String> observed){
        if(!(stack.getItem() instanceof ElectricBladeItem blade))return;
        String marker=stack.getOrDefault(SISlashBlade.BLADE_ID.get(),"");
        if(!marker.startsWith("network-"))return;
        int stage=Integer.parseInt(marker.split("-")[1]);
        var spec=BladeSpec.ALL.get(stage);
        if(stack.getItem()!=SISlashBlade.BLADES.get(spec.id()).get()
            || blade.getEnergy(stack)!=blade.getMaxEnergy()/2-stage
            || stack.getOrDefault(SISlashBlade.EFFECT_COOLDOWN.get(),0)!=stage+1
            || stack.getOrDefault(SISlashBlade.EFFECT_ALTERNATE.get(),false)!=(stage%2==0))
            throw new IllegalStateException("component/equipment mismatch at "+stage);
        observed.add(spec.id());
    }
    private static void finish(Minecraft mc,Throwable error){
        finished=true;var result=new LinkedHashMap<String,Object>();
        result.put("success",error==null);result.put("death_seen",deathSeen);result.put("connection_retries",retries);result.put("own_inventory",own);result.put("remote_equipment",remote);result.put("wave_owner_received",driveSeen);
        result.put("scope",Boolean.getBoolean("scex.acceptance.chunk")?"Chunk unload/reload fixture; initial fox_elf identity, EU and components received; see server report for unload assertions":Boolean.getBoolean("scex.acceptance.resume")?"Actual dedicated-server reconnection; saved fox_elf identity, EU and custom components received":"Actual dedicated-server loopback connection; ten blade identities, EU and custom components received in inventory and other-player equipment");
        if(error!=null){result.put("failure",error.toString());error.printStackTrace();}
        if(evidence!=null)evidence.finish(result);
        try{Files.writeString(Path.of(mc.gameDirectory.getAbsolutePath(),Boolean.getBoolean("scex.acceptance.chunk")?"chunk-client.json":Boolean.getBoolean("scex.acceptance.resume")?"persistence-client.json":"network-client.json"),new GsonBuilder().setPrettyPrinting().create().toJson(result));}catch(Exception e){e.printStackTrace();}
        mc.stop();
    }
}
