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
    private final boolean comboMode=Boolean.getBoolean("scex.acceptance.combos");
    private static final boolean COMPARE=Boolean.getBoolean("scex.acceptance.compare");
    private static final String[] COMBO_NAMES=COMPARE?new String[]{"slashblade:combo_a1","legacy_saya1","slashblade:combo_a2","legacy_saya2","slashblade:combo_c","legacy_battou"}:new String[]{"legacy_saya1","legacy_saya2","legacy_battou"};
    private static net.minecraft.resources.ResourceLocation comboId(String name) {return name.contains(":")?net.minecraft.resources.ResourceLocation.parse(name):SISlashBlade.id(name);}
    private int ticks,step=-1,syncWait;
    private boolean done;
    private String pendingScreenshot;
    private final ArrayList<String> captured=new ArrayList<>();
    private final LinkedHashMap<String,Object> result=new LinkedHashMap<>();
    public ClientAcceptance() {
        // Match packaged-client behavior: this renderer probe does not use GameTest.
        // IDE auto-discovery eagerly loads optional third-party GameTest classes.
        if(Boolean.getBoolean("scex.acceptance.pack")) net.minecraft.SharedConstants.IS_RUNNING_IN_IDE=false;
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderFrameEvent.Pre e)-> {
            var mc=Minecraft.getInstance();
            if(!comboMode || done || ((ticks<30 || ticks>40) && pendingScreenshot==null) || mc.player==null || mc.level==null)return;
            var pose=mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess.of(mc.player.getMainHandItem()).orElse(null);
            if(pose!=null) {pose.setComboSeq(comboId(COMBO_NAMES[step%COMBO_NAMES.length]));pose.setLastActionTime(mc.level.getGameTime()-2);
                NeoForge.EVENT_BUS.post(new mods.flammpfeil.slashblade.event.BladeMotionEvent(mc.player,comboId(COMBO_NAMES[step%COMBO_NAMES.length]),mc.level.getGameTime()-2));}
            mc.gui.getChat().clearMessages(true);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderFrameEvent.Post e)-> {
            if(Boolean.getBoolean("scex.acceptance.network")) NetworkClientAcceptance.frame(Minecraft.getInstance());
            if(pendingScreenshot!=null) {
                var mc=Minecraft.getInstance();
                Screenshot.grab(mc.gameDirectory,pendingScreenshot,mc.getMainRenderTarget(),message->{});
                captured.add(pendingScreenshot);pendingScreenshot=null;
            }
        });
    }
    private void tick(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        if(Boolean.getBoolean("scex.acceptance.network")){NetworkClientAcceptance.tick(mc);return;}
        if(done || mc.player==null || mc.level==null || mc.getSingleplayerServer()==null || mc.screen!=null || mc.getOverlay()!=null) return;
        try {
            mc.options.pauseOnLostFocus=false;
            if(step<0) {step=0;ticks=0;setup(mc);equip(mc);return;}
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
            if(ticks>=50 && pendingScreenshot==null) {
                if(++step>=(COMPARE?1:BladeSpec.ALL.size())*(comboMode?COMBO_NAMES.length:2)) {finish(mc,null);return;}
                ticks=0;equip(mc);
            }
        } catch(Throwable error) {finish(mc,error);}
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
        done=true;result.put("success",error==null);result.put("screenshots",captured);
        result.put("scope","Programmatic real-client renderer and server inventory synchronization probe; not manual skill-input or multiplayer acceptance");
        if(error!=null) {result.put("failure",error.toString());error.printStackTrace();}
        try {Files.writeString(Path.of(mc.gameDirectory.getAbsolutePath(),COMPARE?"compare-acceptance.json":comboMode?"combo-acceptance.json":"client-acceptance.json"),new GsonBuilder().setPrettyPrinting().create().toJson(result));}
        catch(Exception failure) {failure.printStackTrace();}
        mc.stop();
    }
}
