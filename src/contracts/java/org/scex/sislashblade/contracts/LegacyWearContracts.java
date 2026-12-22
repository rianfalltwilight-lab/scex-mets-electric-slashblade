package org.scex.sislashblade.contracts;

import com.miophas.singularity_iteration.common.registry.mio_icif_data_components;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import mods.flammpfeil.slashblade.capability.concentrationrank.CapabilityConcentrationRank;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.registry.ComboStateRegistry;
import mods.flammpfeil.slashblade.registry.SlashBladeItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.GameType;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayer;
import org.scex.sislashblade.ElectricBladeItem;
import org.scex.sislashblade.SISlashBlade;

/** Small runtime probe; also runs unchanged against the unfixed dev.10 main JAR. */
final class LegacyWearContracts {
    private static final String MODERN="slashblade_legacy_compat.modern_mode";

    static void run(ServerLevel world,Map<String,Object> results) throws ReflectiveOperationException {
        boolean legacyPresent=ModList.get().isLoaded("slashblade_legacy_compat");
        String expected=System.getProperty("scex.contracts.legacyWearExpected","");
        check(expected.equals("present") || expected.equals("absent"),"set legacyWearExpected=present or absent");
        check(legacyPresent==expected.equals("present"),"legacy dependency presence differs from requested matrix");
        results.put("legacy_present",legacyPresent);
        var passed=new ArrayList<String>();
        results.put("legacy_wear_passed",passed);
        var debits=new ArrayList<Map<String,Object>>();
        results.put("legacy_wear_debits",debits);
        var owner=new FakePlayer(world,new GameProfile(UUID.fromString("423db27f-a7e7-443b-acf7-cc9a22d0f0e9"),"SCEXWearTest"));
        var existing=new HashSet<UUID>();world.getAllEntities().forEach(e->existing.add(e.getUUID()));
        try {
            owner.setGameMode(GameType.SURVIVAL);
            owner.setPos(world.getSharedSpawnPos().getCenter().add(0,40,0));
            check(world.addFreshEntity(owner),"wear fixture player registration");
            for(boolean modern:legacyPresent?List.of(false,true):List.of(true)) {
                String mode=legacyPresent?(modern?"modern":"legacy"):"native_without_legacy";
                owner.getPersistentData().putBoolean(MODERN,modern);
                if(legacyPresent) {
                    boolean active=(Boolean)Class.forName("org.scex.slashbladelegacy.LegacyMode")
                        .getMethod("legacy",Entity.class).invoke(null,owner);
                    check(active==!modern,"restoreLegacyCombat/mode fixture inactive: "+mode);
                }
                lastEnergyArts(world,owner,legacyPresent,mode,passed);
                for(String effect:List.of("plain","wear_increase","wear_reduce","wear_zero")) {
                    var stack=electric("trblade_first");
                    var blade=(ElectricBladeItem)stack.getItem();
                    if(!effect.equals("plain")) {
                        stack.set(DataComponents.CUSTOM_NAME,Component.literal("wear-context"));
                        stack.enchant(world.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                            .getOrThrow(ResourceKey.create(Registries.ENCHANTMENT,
                                ResourceLocation.fromNamespaceAndPath("si_slashblade_contracts",effect))),1);
                    }
                    bind(stack,owner,legacyPresent);
                    owner.setItemSlot(EquipmentSlot.MAINHAND,stack);
                    int requested=effect.equals("plain")?7:effect.equals("wear_increase")?1:10;
                    int finalWear=switch(effect) {case "plain" -> 7;case "wear_increase" -> 141;case "wear_reduce" -> 5;default -> 0;};
                    for(long start:List.of(blade.getMaxEnergy(),1L,0L)) {
                        String name=mode+"/"+effect+"/"+start;
                        blade.setEnergy(stack,start);
                        var state=BladeStateAccess.of(stack).orElseThrow();state.setProudSoulCount(4567);
                        var broken=new AtomicInteger();
                        stack.hurtAndBreak(requested,world,owner,item->broken.incrementAndGet());
                        check(stack.getCount()==1,name+": electric blade physically removed");
                        long next=Math.max(0,start-((long)finalWear*blade.getMaxEnergy()+stack.getMaxDamage()-1L)/stack.getMaxDamage());
                        // Read the stored SI component before getEnergy/reconcile: settlement must be immediate.
                        check(stack.get(mio_icif_data_components.BATTERY_ENERGY.get()).energy()==next,name+": final wear not settled exactly once");
                        check(broken.get()==0 && state.getProudSoulCount()==4567,name+": physical break callback or soul mutation");
                        check(blade.getEnergy(stack)==next,name+": projected wear duplicated charge");
                        blade.reconcile(stack);
                        check(blade.getEnergy(stack)==next,name+": reconciliation duplicated charge");
                        check(stack.getDamageValue()<stack.getMaxDamage(),name+": physical durability reached destruction boundary");
                        var debit=new LinkedHashMap<String,Object>();
                        debit.put("case",name);debit.put("requested_wear",requested);debit.put("final_wear",finalWear);
                        debit.put("initial_eu",start);debit.put("settled_eu",next);debits.add(debit);passed.add(name);
                    }
                }
                ordinaryBlades(world,owner,legacyPresent,mode,passed);
            }
        } finally {
            var created=new ArrayList<Entity>();
            world.getAllEntities().forEach(e->{if(!existing.contains(e.getUUID()))created.add(e);});
            created.forEach(Entity::discard);owner.discard();
        }
    }

    private static void lastEnergyArts(ServerLevel world,FakePlayer owner,boolean legacyPresent,String mode,List<String> passed)
        throws ReflectiveOperationException {
        for(String[] test:List.of(new String[]{"hyperblade_second","energy_level_transition"},
                                  new String[]{"kineticenergyblade_final","kinetic_impact"})) {
            var stack=electric(test[0]);var blade=(ElectricBladeItem)stack.getItem();
            bind(stack,owner,legacyPresent);owner.setItemSlot(EquipmentSlot.MAINHAND,stack);
            var rank=owner.getData(CapabilityConcentrationRank.RANK_POINT.get());
            rank.setRawRankPoint(0);rank.setLastUpdte(world.getGameTime());
            blade.setEnergy(stack,1);
            var before=new HashSet<UUID>();world.getAllEntities().forEach(e->before.add(e.getUUID()));
            String name=mode+"/"+test[1]+"/last_1_eu";
            try {
                ComboStateRegistry.REGISTRY.get(SISlashBlade.id(test[1])).clickAction(owner);
            } catch(RuntimeException failure) {
                // The old SA can access its blade state immediately after legacy removes it.
                if(stack.getCount()!=1) throw new AssertionError(name+": electric blade physically removed",failure);
                throw failure;
            }
            check(stack.getCount()==1,name+": electric blade physically removed");
            check(stack.get(mio_icif_data_components.BATTERY_ENERGY.get()).energy()==0,name+": last EU not consumed");
            check(BladeStateAccess.of(stack).orElseThrow().isBroken(),name+": empty EU must disable blade");
            var spawned=new ArrayList<Entity>();world.getAllEntities().forEach(e->{if(!before.contains(e.getUUID()))spawned.add(e);});
            check(spawned.size()==1,name+": last-energy skill must execute once");spawned.forEach(Entity::discard);passed.add(name);
            before.clear();world.getAllEntities().forEach(e->before.add(e.getUUID()));
            ComboStateRegistry.REGISTRY.get(SISlashBlade.id(test[1])).clickAction(owner);
            spawned.clear();world.getAllEntities().forEach(e->{if(!before.contains(e.getUUID()))spawned.add(e);});
            check(spawned.isEmpty() && stack.getCount()==1 && blade.getEnergy(stack)==0,mode+"/"+test[1]+": zero EU activated skill or lost item");
            passed.add(mode+"/"+test[1]+"/zero_eu_denied");
        }
    }

    private static void ordinaryBlades(ServerLevel world,FakePlayer owner,boolean legacyPresent,String mode,List<String> passed)
        throws ReflectiveOperationException {
        var stack=SlashBladeItems.SLASHBLADE.get().getDefaultInstance();
        stack.set(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
        var state=BladeStateAccess.of(stack).orElseThrow();
        // Respect both older non-destructible blades and the newer configurable boundary.
        boolean destructible=((mods.flammpfeil.slashblade.item.ItemSlashBlade)stack.getItem()).isDestructable(stack);
        bind(stack,owner,legacyPresent);owner.setItemSlot(EquipmentSlot.MAINHAND,stack);
        stack.setDamageValue(0);
        var broken=new AtomicInteger();
        stack.hurtAndBreak(3,world,owner,item->broken.incrementAndGet());
        check(stack.getDamageValue()==3 && stack.getCount()==1 && broken.get()==0,mode+": ordinary SlashBlade wear changed");
        stack.hurtAndBreak(stack.getMaxDamage()+1,world,owner,item->broken.incrementAndGet());
        check((destructible?stack.isEmpty():stack.getCount()==1 && state.isBroken()) && broken.get()==1,
            mode+": ordinary SlashBlade break behavior changed");
        var sword=Items.DIAMOND_SWORD.getDefaultInstance();broken.set(0);
        sword.hurtAndBreak(sword.getMaxDamage()+1,world,owner,item->broken.incrementAndGet());
        check(sword.isEmpty() && broken.get()==1,mode+": vanilla sword physical break suppressed");
        passed.add(mode+"/ordinary_blades_unchanged");
    }

    private static ItemStack electric(String id) {
        var stack=SISlashBlade.BLADES.get(id).get().getDefaultInstance();
        stack.set(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
        return stack;
    }

    private static void bind(ItemStack stack,FakePlayer owner,boolean legacyPresent) throws ReflectiveOperationException {
        if(legacyPresent) Class.forName("org.scex.slashbladelegacy.LegacyMode")
            .getMethod("bind",ItemStack.class,Entity.class).invoke(null,stack,owner);
    }

    private static void check(boolean ok,String message) {if(!ok)throw new AssertionError(message);}
}
