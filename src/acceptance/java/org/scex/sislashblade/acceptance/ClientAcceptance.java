package org.scex.sislashblade.acceptance;

import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.CameraType;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import mods.flammpfeil.slashblade.registry.slashblade.SlashBladeDefinition;
import org.scex.sislashblade.BladeSpec;
import org.scex.sislashblade.SISlashBlade;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;

/** Separate graphical integration probe. Never included in the distributable mod. */
@Mod(value="si_slashblade_acceptance",dist=Dist.CLIENT)
public final class ClientAcceptance {
    private final InputClientAcceptance input=Boolean.getBoolean("scex.acceptance.input")?new InputClientAcceptance():null;
    private final boolean comboMode=Boolean.getBoolean("scex.acceptance.combos");
    private final boolean flightOnly=Boolean.getBoolean("scex.acceptance.flightOnly");
    private static final boolean COMPARE=Boolean.getBoolean("scex.acceptance.compare");
    private static final String[] COMBO_NAMES=COMPARE?new String[]{"slashblade:combo_a1","legacy_saya1","slashblade:combo_a2","legacy_saya2","slashblade:combo_c","legacy_battou"}:new String[]{"legacy_saya1","legacy_saya2","legacy_battou"};
    private static net.minecraft.resources.ResourceLocation comboId(String name) {return name.contains(":")?net.minecraft.resources.ResourceLocation.parse(name):SISlashBlade.id(name);}
    private int ticks,step=-1,syncWait;
    private boolean done;
    private org.scex.sislashblade.validation.RunEvidence evidence;
    private String pendingScreenshot;
    private String writingScreenshot;
    private final ArrayList<String> captured=new ArrayList<>();
    private final LinkedHashMap<String,Object> result=new LinkedHashMap<>();
    private final ParticleClientAcceptance particleFlight=new ParticleClientAcceptance();
    public ClientAcceptance() {
        // Match packaged-client behavior: this renderer probe does not use GameTest.
        // IDE auto-discovery eagerly loads optional third-party GameTest classes.
        if(Boolean.getBoolean("scex.acceptance.pack")) net.minecraft.SharedConstants.IS_RUNNING_IN_IDE=false;
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderFrameEvent.Pre e)-> {
            var mc=Minecraft.getInstance();
            if(!comboMode || done || step<0 || ((ticks<30 || ticks>40) && pendingScreenshot==null) || mc.player==null || mc.level==null)return;
            var pose=mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess.of(mc.player.getMainHandItem()).orElse(null);
            if(pose!=null) {pose.setComboSeq(comboId(COMBO_NAMES[step%COMBO_NAMES.length]));pose.setLastActionTime(mc.level.getGameTime()-2);
                NeoForge.EVENT_BUS.post(new mods.flammpfeil.slashblade.event.BladeMotionEvent(mc.player,comboId(COMBO_NAMES[step%COMBO_NAMES.length]),mc.level.getGameTime()-2));}
            mc.gui.getChat().clearMessages(true);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderFrameEvent.Post e)-> {
            if(input!=null){input.frame(Minecraft.getInstance());return;}
            if(Boolean.getBoolean("scex.acceptance.network")) NetworkClientAcceptance.frame(Minecraft.getInstance());
            if(pendingScreenshot!=null) {
                var mc=Minecraft.getInstance();
                String name=pendingScreenshot;pendingScreenshot=null;writingScreenshot=name;
                Path file=mc.gameDirectory.toPath().resolve("screenshots").resolve(name);
                try {
                    Files.deleteIfExists(file);
                    Screenshot.grab(mc.gameDirectory,name,mc.getMainRenderTarget(),message->mc.execute(()->{
                        if(done)return;
                        try {
                            if(!Files.isRegularFile(file) || Files.size(file)<=8)
                                throw new IllegalStateException("screenshot was not written: "+name+"; "+message.getString());
                            captured.add(name);writingScreenshot=null;
                        } catch(Exception failure) {finish(mc,failure);}
                    }));
                } catch(Exception failure) {finish(mc,failure);}
            }
        });
    }
    private void tick(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        if(input!=null){input.tick(mc);return;}
        if(Boolean.getBoolean("scex.acceptance.network")){NetworkClientAcceptance.tick(mc);return;}
        if(done || mc.player==null || mc.level==null || mc.getSingleplayerServer()==null || mc.screen!=null || mc.getOverlay()!=null) return;
        try {
            if(evidence==null)evidence=org.scex.sislashblade.validation.RunEvidence.begin(mc.gameDirectory.toPath(),flightOnly?"flight":comboMode?"combo":"client");
            mc.options.pauseOnLostFocus=false;
            if(step<0) {
                if(!particleFlight.isDone()) {particleFlight.tick(mc,result,name->pendingScreenshot=name,captured::contains);return;}
                if(flightOnly) {verifyParticleInterpolation(mc);finish(mc,null);return;}
                step=0;ticks=0;verifyParticleInterpolation(mc);setup(mc);equip(mc);return;
            }
            if(++ticks==30) {
                var stack=mc.player.getMainHandItem();
                var expected=BladeSpec.ALL.get(step/(comboMode?COMBO_NAMES.length:2)).id();
                if(stack.getItem()!=SISlashBlade.BLADES.get(expected).get()) {
                    if(++syncWait>200)throw new IllegalStateException("server inventory sync failed: "+expected);
                    --ticks;return;
                }
                syncWait=0;
                if(comboMode) {
                    // Inventory delivery is asserted above; sample the native pose at a known client time.
                    var pose=mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess.of(stack).orElseThrow();
                    pose.setComboSeq(comboId(COMBO_NAMES[step%COMBO_NAMES.length]));pose.setLastActionTime(mc.level.getGameTime());
                }
                var renderer=IClientItemExtensions.of(stack).getCustomRenderer();
                if(!renderer.getClass().getName().contains("SlashBladeTEISR")) throw new IllegalStateException("wrong blade renderer: "+renderer);
                var buffers=mc.renderBuffers().bufferSource();
                for(var context: new ItemDisplayContext[]{ItemDisplayContext.GUI,ItemDisplayContext.GROUND,ItemDisplayContext.FIXED})
                    renderer.renderByItem(stack,context,new PoseStack(),buffers,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
                buffers.endBatch();
                result.put(expected+"_renderer",renderer.getClass().getName());
            }
            if(ticks==(comboMode?32:40)) {
                mc.gui.getChat().clearMessages(true);
                String name=String.format((COMPARE?"compare-":comboMode?"combo-":"blade-")+"%02d-%s-%s.png",step,BladeSpec.ALL.get(step/(comboMode?COMBO_NAMES.length:2)).id(),comboMode?COMBO_NAMES[step%COMBO_NAMES.length].replace(":","-"):(step%2==0?"first":"third"));
                // Tick catch-up can run several ticks before any frame; capture only after a real render.
                pendingScreenshot=name;
            }
            if(writingScreenshot!=null && ticks>250)throw new IllegalStateException("screenshot write timed out: "+writingScreenshot);
            if(ticks>=50 && pendingScreenshot==null && writingScreenshot==null) {
                if(++step>=(COMPARE?1:BladeSpec.ALL.size())*(comboMode?COMBO_NAMES.length:2)) {finish(mc,null);return;}
                ticks=0;equip(mc);
            }
        } catch(Throwable error) {finish(mc,error);}
    }
    private void verifyParticleInterpolation(Minecraft mc) {
        var origin=mc.player.position();
        for(float yaw:new float[]{0,90,180,-90})for(float pitch:new float[]{-30,0,30}) {
            var sword=new org.scex.sislashblade.combat.ParticleSword(org.scex.sislashblade.combat.RevolutionArts.SWORD.get(),mc.level);
            sword.setPos(origin);
            var destination=origin.add(3,1,2);
            // These are the callbacks used by native movement packets; a velocity update
            // must not start a second client-side flight simulation during server delay.
            sword.lerpMotion(1.75,0,0);sword.tick();
            if(sword.position().distanceToSqr(origin)>1e-10)throw new IllegalStateException("client sword extrapolated without a position update");
            sword.lerpTo(destination.x,destination.y,destination.z,yaw,pitch,3);
            for(int tick=0;tick<3;tick++)sword.tick();
            if(sword.position().distanceToSqr(destination)>1e-10
                || Math.abs(net.minecraft.util.Mth.wrapDegrees(sword.getYRot()-yaw))>0.001
                || Math.abs(net.minecraft.util.Mth.wrapDegrees(sword.getXRot()-pitch))>0.001)
                throw new IllegalStateException("client sword did not converge to synchronized pose");
            sword.tick();
            if(sword.position().distanceToSqr(destination)>1e-10)throw new IllegalStateException("client sword moved beyond synchronized pose");
            sword.discard();
        }
        result.put("particle_client_packet_callback_interpolation",true);
    }
    private void setup(Minecraft mc) {
        var server=mc.getSingleplayerServer();var id=mc.player.getUUID();
        server.execute(()->{
            var player=server.getPlayerList().getPlayer(id);if(player==null) return;
            var world=player.serverLevel();BlockPos center=world.getSharedSpawnPos().atY(180);
            for(int x=-8;x<=8;x++) for(int z=-8;z<=8;z++) world.setBlockAndUpdate(center.offset(x,-1,z),Blocks.QUARTZ_BLOCK.defaultBlockState());
            world.setDayTime(6000);world.setWeatherParameters(6000,0,false,false);
            player.setGameMode(GameType.CREATIVE);player.getAbilities().flying=true;player.onUpdateAbilities();
            player.teleportTo(world,center.getX()+0.5,180,center.getZ()+0.5,java.util.Set.of(),0,12);
        });
    }
    private void equip(Minecraft mc) {
        var server=mc.getSingleplayerServer();var id=mc.player.getUUID();var spec=BladeSpec.ALL.get(step/(comboMode?COMBO_NAMES.length:2));var comboName=COMBO_NAMES[step%COMBO_NAMES.length];
        mc.options.setCameraType(comboMode?(COMPARE || step%COMBO_NAMES.length==0?CameraType.FIRST_PERSON:CameraType.THIRD_PERSON_BACK):(step%2==0?CameraType.FIRST_PERSON:CameraType.THIRD_PERSON_FRONT));
        server.execute(()->{
            var player=server.getPlayerList().getPlayer(id);if(player==null) return;
            var blade=server.registryAccess().lookupOrThrow(SlashBladeDefinition.REGISTRY_KEY)
                .getOrThrow(ResourceKey.create(SlashBladeDefinition.REGISTRY_KEY,SISlashBlade.id("legacy/"+spec.id()))).value().getBlade(server.registryAccess());
            if(comboMode) {
                var state=mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess.of(blade).orElseThrow();
                state.setComboSeq(comboId(comboName));state.setLastActionTime(player.level().getGameTime());
            }
            player.getInventory().selected=0;player.getInventory().setItem(0,blade);player.inventoryMenu.broadcastChanges();
        });
    }
    private void finish(Minecraft mc,Throwable error) {
        particleFlight.cleanup(mc);
        done=true;result.put("success",error==null);result.put("screenshots",captured);
        result.put("scope",flightOnly?"Real integrated-server particle launches, tracked client motion, side-camera renderer screenshots and packet interpolation; not manual skill-input or multiplayer acceptance":
            "Programmatic real-client renderer and server inventory synchronization probe; not manual skill-input or multiplayer acceptance");
        if(error!=null) {result.put("failure",error.toString());error.printStackTrace();}
        if(evidence!=null)evidence.finish(result);
        try {Files.writeString(Path.of(mc.gameDirectory.getAbsolutePath(),COMPARE?"compare-acceptance.json":comboMode?"combo-acceptance.json":"client-acceptance.json"),new GsonBuilder().setPrettyPrinting().create().toJson(result));}
        catch(Exception failure) {failure.printStackTrace();}
        mc.stop();
    }
}
