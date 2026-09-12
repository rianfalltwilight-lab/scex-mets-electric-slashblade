package org.scex.sislashblade.combat;

import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.capability.concentrationrank.CapabilityConcentrationRank;
import mods.flammpfeil.slashblade.capability.inputstate.CapabilityInputState;
import mods.flammpfeil.slashblade.event.SlashBladeEvent;
import mods.flammpfeil.slashblade.init.DefaultResources;
import mods.flammpfeil.slashblade.registry.combo.ComboState;
import mods.flammpfeil.slashblade.util.AttackManager;
import mods.flammpfeil.slashblade.util.InputCommand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.scex.sislashblade.ElectricBladeItem;
import org.scex.sislashblade.SISlashBlade;

/** Legacy ground right-click sheath strikes; animation uses existing modern SlashBlade motion. */
public final class LegacyCombos {
    private static final DeferredRegister<ComboState> COMBOS=DeferredRegister.create(ComboState.REGISTRY_KEY,SISlashBlade.MOD_ID);
    static {
        COMBOS.register("legacy_saya1",()->ComboState.Builder.newInstance().startAndEnd(1,10).timeout(700).priority(100)
            .motionLoc(DefaultResources.ExMotionLocation).next(user->SISlashBlade.id("legacy_saya2"))
            .nextOfTimeout(user->ResourceLocation.parse("slashblade:none")).clickAction(LegacyCombos::saya).build());
        COMBOS.register("legacy_saya2",()->ComboState.Builder.newInstance().startAndEnd(100,115).timeout(500).priority(100)
            .motionLoc(DefaultResources.ExMotionLocation).next(user->SISlashBlade.id("legacy_battou"))
            .nextOfTimeout(user->ResourceLocation.parse("slashblade:none")).clickAction(LegacyCombos::saya).build());
        COMBOS.register("legacy_battou",()->ComboState.Builder.newInstance().startAndEnd(400,418).priority(100)
            .motionLoc(DefaultResources.ExMotionLocation).next(user->ResourceLocation.parse("slashblade:none"))
            .nextOfTimeout(user->ResourceLocation.parse("slashblade:combo_c_end")).clickAction(LegacyCombos::battou).build());
        int[][] frames={{200,218},{1600,1637},{1,10},{100,115},{400,418},{1500,1537}};
        int[] resetMillis={1250,1250,1000,1000,600,1250};
        for(int i=1;i<=6;i++) {
            final int stage=i;int[] motion=frames[i-1];
            COMBOS.register("legacy_force"+stage,()->ComboState.Builder.newInstance().startAndEnd(motion[0],motion[1]).timeout(resetMillis[stage-1]-(int)((motion[1]-motion[0])*1000.0/30)).priority(100)
                .motionLoc(DefaultResources.ExMotionLocation)
                .next(user->stage<6 && hasOffhandBlade(user)?SISlashBlade.id("legacy_force"+(stage+1)):ResourceLocation.parse("slashblade:none"))
                .nextOfTimeout(user->ResourceLocation.parse("slashblade:none"))
                .clickAction(stage==3 || stage==4?LegacyCombos::saya:LegacyCombos::forceEdge).build());
        }
    }
    private LegacyCombos() {}
    public static void register(IEventBus bus) {COMBOS.register(bus);NeoForge.EVENT_BUS.addListener(LegacyCombos::next);}
    public static boolean isSaya(ResourceLocation combo) {
        if(combo.getNamespace().equals("slashblade_legacy_compat")) return java.util.Set.of("saya1","saya2","force3","force4").contains(combo.getPath());
        return combo.getNamespace().equals(SISlashBlade.MOD_ID) && (combo.getPath().equals("legacy_saya1") || combo.getPath().equals("legacy_saya2") || combo.getPath().equals("legacy_force3") || combo.getPath().equals("legacy_force4"));
    }
    private static void next(SlashBladeEvent.NextComboEvent event) {
        if(!(event.getBlade().getItem() instanceof ElectricBladeItem) || !event.getUser().onGround()
            || !ResourceLocation.parse("slashblade:combo_a1").equals(event.getNextCombo()))return;
        var input=event.getUser().getData(CapabilityInputState.INPUT_STATE.get()).getCommands(event.getUser());
        if(input.contains(InputCommand.R_CLICK) && !input.contains(InputCommand.L_CLICK))event.setNextCombo(SISlashBlade.id(hasOffhandBlade(event.getUser())?"legacy_force1":"legacy_saya1"));
    }
    private static boolean hasOffhandBlade(LivingEntity user) {return user.getOffhandItem().getItem() instanceof mods.flammpfeil.slashblade.item.ItemSlashBlade;}
    private static Vec3 forward(LivingEntity user) {return user.getLookAngle().multiply(1,0,1).normalize();}
    private static void saya(LivingEntity user) {
        if(!(user.level() instanceof ServerLevel level) || !(user.getMainHandItem().getItem() instanceof ElectricBladeItem))return;
        var stack=user.getMainHandItem();var state=BladeStateAccess.of(stack).orElseThrow();
        int rank=user.getData(CapabilityConcentrationRank.RANK_POINT.get()).getRank(level.getGameTime()).level;
        float base=rank<3 || state.isBroken()?2:5+(state.getKillCount()>=1000?state.getAttackAmplifier()*0.5f:0);
        boolean force=state.getComboSeq().getPath().startsWith("legacy_force");
        var area=user.getBoundingBox().inflate(1.2,force?1.25:0.25,1.2).move(forward(user).scale(2).add(0,force?0.5:0,0));
        var seen=new java.util.HashSet<java.util.UUID>();
        for(var hit:CombatTargets.within(level,user,area,6)) {
            var target=CombatTargets.living(hit);if(target==null || !seen.add(target.getUUID()))continue;
            float damage=EnchantmentHelper.modifyDamage(level,stack,hit,user.damageSources().mobAttack(user),base);
            damage=Math.max(0,Math.min(damage,target.getHealth()-1));
            if(damage>0)CombatTargets.attack(user.damageSources().mobAttack(user),damage,hit,true,true);
            stack.getItem().hurtEnemy(stack,target,user);
        }
    }
    private static void forceEdge(LivingEntity user) {
        if(!(user.level() instanceof ServerLevel level))return;
        var state=BladeStateAccess.of(user.getMainHandItem()).orElseThrow();
        var area=state.isBroken()?user.getBoundingBox().inflate(1,0,1).move(forward(user)):
            user.getBoundingBox().inflate(1.2,1.25,1.2).move(forward(user).scale(2).add(0,0.5,0));
        for(var target:CombatTargets.within(level,user,area,8))AttackManager.doMeleeAttack(user,target,true,true);
    }
    private static void battou(LivingEntity user) {
        if(!(user.level() instanceof ServerLevel level) || !(user.getMainHandItem().getItem() instanceof ElectricBladeItem))return;
        var stack=user.getMainHandItem();var state=BladeStateAccess.of(stack).orElseThrow();
        boolean perfect=stack.getDamageValue()==0 && stack.isEnchanted() && !state.isSealed();
        var area=state.isBroken()?user.getBoundingBox().inflate(1,0,1).move(forward(user)):
            perfect?user.getBoundingBox().inflate(5,0.75,5):user.getBoundingBox().inflate(2,0.75,2).move(forward(user).scale(2.5));
        for(var target:CombatTargets.within(level,user,area,12))AttackManager.doMeleeAttack(user,target,true,true);
        if(perfect)stack.hurtAndBreak(10,user,net.minecraft.world.entity.EquipmentSlot.MAINHAND);
    }
}
