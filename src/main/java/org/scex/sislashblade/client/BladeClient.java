package org.scex.sislashblade.client;

import mods.flammpfeil.slashblade.client.renderer.SlashBladeTEISR;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.world.item.Item;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import org.scex.sislashblade.SISlashBlade;
import org.scex.sislashblade.combat.RevolutionArts;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import mods.flammpfeil.slashblade.client.renderer.entity.SummonedSwordRenderer;
import mods.flammpfeil.slashblade.client.renderer.entity.JudgementCutRenderer;
import org.scex.sislashblade.combat.FoxArts;
import org.scex.sislashblade.combat.BladeField;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.resources.ResourceLocation;

@EventBusSubscriber(modid=SISlashBlade.MOD_ID,bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class BladeClient {
    @SubscribeEvent public static void setup(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) {
        if(net.neoforged.fml.ModList.get().isLoaded("playeranimator"))event.enqueueWork(BladeClient::playerAnimations);
    }
    @SuppressWarnings("unchecked")
    private static void playerAnimations() {
        // Keep Player Animator optional: its API is not part of our locked compile dependencies.
        // Reuse the installed SlashBlade player VMD and the same frame ranges as each blade motion.
        try {
            var bridge=Class.forName("mods.flammpfeil.slashblade.compat.playerAnim.PlayerAnimationOverrider");
            var instance=bridge.getMethod("getInstance").invoke(null);
            var animations=(java.util.Map<ResourceLocation,Object>)bridge.getMethod("getAnimation").invoke(instance);
            var constructor=Class.forName("mods.flammpfeil.slashblade.compat.playerAnim.VmdAnimation")
                .getConstructor(ResourceLocation.class,double.class,double.class,boolean.class);
            var additions=new java.util.LinkedHashMap<ResourceLocation,Object>();
            for(var id:mods.flammpfeil.slashblade.registry.ComboStateRegistry.REGISTRY.keySet()) {
                if(!id.getNamespace().equals(SISlashBlade.MOD_ID))continue;
                var combo=mods.flammpfeil.slashblade.registry.ComboStateRegistry.REGISTRY.get(id);
                var motion=combo.getMotionLoc().equals(mods.flammpfeil.slashblade.init.DefaultResources.testLocation)
                    ?mods.flammpfeil.slashblade.init.DefaultResources.testPLLocation
                    :ResourceLocation.parse("slashblade:model/pa/player_motion.vmd");
                additions.put(id,constructor.newInstance(motion,(double)combo.getStartFrame(),(double)combo.getEndFrame(),combo.getLoop()));
            }
            animations.putAll(additions);
        } catch(ReflectiveOperationException | LinkageError | RuntimeException error) {
            com.mojang.logging.LogUtils.getLogger().warn("Optional Player Animator bridge unavailable; keeping native SlashBlade animation",error);
        }
    }

    @SubscribeEvent public static void entities(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(RevolutionArts.DRIVE.get(),mods.flammpfeil.slashblade.client.renderer.entity.DriveRenderer::new);
        event.registerEntityRenderer(RevolutionArts.SWORD.get(),SummonedSwordRenderer::new);
        event.registerEntityRenderer(FoxArts.DIMENSION.get(),JudgementCutRenderer::new);
        event.registerEntityRenderer(FoxArts.FIELD.get(),context->new EntityRenderer<BladeField>(context) {
            @Override public ResourceLocation getTextureLocation(BladeField entity) {
                return ResourceLocation.fromNamespaceAndPath("minecraft","textures/misc/white.png");
            }
        });
    }
    @SubscribeEvent public static void register(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            private final BlockEntityWithoutLevelRenderer renderer=new SlashBladeTEISR(
                Minecraft.getInstance().getBlockEntityRenderDispatcher(),Minecraft.getInstance().getEntityModels());
            @Override public BlockEntityWithoutLevelRenderer getCustomRenderer() { return renderer; }
        },SISlashBlade.BLADES.values().stream().map(x->(Item)x.get()).toArray(Item[]::new));
    }
}
