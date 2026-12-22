package org.scex.sislashblade.client;

import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.event.client.RenderOverrideEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.scex.sislashblade.SISlashBlade;
import org.scex.sislashblade.ElectricBladeItem;
import org.scex.sislashblade.combat.LegacyCombos;

/** Reuse the original OBJ sheath group for a sheath strike; no fabricated mesh or keyframes. */
@EventBusSubscriber(modid=SISlashBlade.MOD_ID,value=Dist.CLIENT)
public final class SheathStrikeRenderer {
    @SubscribeEvent public static void render(RenderOverrideEvent event) {
        if(!(event.getStack().getItem() instanceof ElectricBladeItem))return;
        var state=BladeStateAccess.of(event.getStack()).orElse(null);
        if(state==null || !LegacyCombos.isSaya(state.getComboSeq()))return;
        var level=net.minecraft.client.Minecraft.getInstance().level;
        var combo=mods.flammpfeil.slashblade.registry.ComboStateRegistry.REGISTRY.get(state.getComboSeq());
        // Rendering a stored/inactive stack must not keep its last sheath pose forever.
        if(level==null || combo==null || Math.max(0,level.getGameTime()-state.getLastActionTime()+1)*50L>combo.getTimeoutMS())return;
        String target=event.getTarget();
        // dev7 already moves its sheath group with the original pose matrix.
        if(state.getComboSeq().getNamespace().equals("slashblade_legacy_compat")
            && (state.getCarryType().name().equals("DEFAULT") || state.getCarryType().name().equals("KATANA"))) {
            if(target.startsWith("blade"))event.setCanceled(true);
            return;
        }
        if(target.startsWith("sheath"))event.setCanceled(true);
        else if(target.startsWith("blade"))event.setTarget(target.contains("luminous")?"sheath_luminous":"sheath");
    }
}


