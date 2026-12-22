package org.scex.sislashblade.contracts;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RepairItemRecipe;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import org.scex.sislashblade.ElectricBladeItem;
import org.scex.sislashblade.BladeSpec;
import org.scex.sislashblade.SISlashBlade;

/** Real menu and ItemSlashBlade entry points for the audited item-data loss paths. */
final class ItemSafetyContracts {
    private static void check(boolean value,String message) {if(!value)throw new AssertionError(message);}
    static void run(ServerLevel world,Map<String,Object> results) {
        var owner=new net.neoforged.neoforge.common.util.FakePlayer(world,
            new com.mojang.authlib.GameProfile(UUID.randomUUID(),"SIItemSafety"));
        owner.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var target=EntityType.ZOMBIE.create(world);
        check(target!=null,"item safety target");
        owner.setPos(world.getSharedSpawnPos().getCenter().add(0,70,0));target.setPos(owner.position().add(0,0,2));
        check(world.addFreshEntity(owner) && world.addFreshEntity(target),"item safety entity registration");
        var existing=new HashSet<UUID>();world.getAllEntities().forEach(e->existing.add(e.getUUID()));
        try {
            finalWearContracts(world,owner,results);
            var stack=SISlashBlade.BLADES.get("trblade_first").get().getDefaultInstance();
            var blade=(ElectricBladeItem)stack.getItem();
            var state=BladeStateAccess.of(stack).orElseThrow();
            state.setKillCount(1234);state.setProudSoulCount(5678);state.setRefine(17);
            state.setSlashArtsKey(ResourceLocation.parse("slashblade:judgement_cut"));
            stack.set(DataComponents.CUSTOM_NAME,Component.literal("养成刀安全回归"));
            blade.setEnergy(stack,12345);
            var recipe=new RepairItemRecipe(CraftingBookCategory.MISC);
            check(!recipe.matches(CraftingInput.of(2,1,List.of(stack.copy(),stack.copy())),world),"two-blade crafting repair accepted");
            var grindstone=new GrindstoneMenu(0,owner.getInventory());
            grindstone.getSlot(0).set(stack.copy());grindstone.getSlot(1).set(stack.copy());
            grindstone.slotsChanged(grindstone.getSlot(0).container);
            check(grindstone.getSlot(2).getItem().isEmpty(),"two-blade grindstone merge accepted");
            var anvil=new AnvilMenu(1,owner.getInventory());
            anvil.getSlot(0).set(stack.copy());anvil.getSlot(1).set(stack.copy());anvil.createResult();
            check(anvil.getSlot(2).getItem().isEmpty(),"two-blade anvil merge accepted");
            anvil.getSlot(1).set(ItemStack.EMPTY);anvil.setItemName("安全改名");anvil.createResult();
            var renamed=anvil.getSlot(2).getItem();
            check(!renamed.isEmpty(),"electric blade rename rejected");
            var renamedState=BladeStateAccess.of(renamed).orElseThrow();
            check(blade.getEnergy(renamed)==12345 && renamedState.getKillCount()==1234
                && renamedState.getProudSoulCount()==5678 && renamedState.getRefine()==17
                && renamedState.getSlashArtsKey().equals(state.getSlashArtsKey())
                && renamed.getHoverName().getString().equals("安全改名"),"anvil rename lost energy or blade state");
            results.put("item_repair_and_anvil_data_safety",true);

            owner.experienceLevel=1000;
            var material=mods.flammpfeil.slashblade.registry.SlashBladeItems.PROUDSOUL_INGOT.get().getDefaultInstance();
            boolean legacyRules=LegacyPresence.active(owner);
            if(legacyRules) {
                legacyRefinement(owner,stack,material,results);
                // The remaining anvil, book, grindstone and mending cases describe the native Resharped rules.
                LegacyPresence.modern(owner,true);
            }
            var refining=stack.copy();var refiningState=BladeStateAccess.of(refining).orElseThrow();
            refiningState.setRefine(0);refiningState.setMaxDamage(blade.spec().durability());
            blade.setEnergy(refining,blade.getMaxEnergy()/2);
            int originalMax=refining.getMaxDamage();long beforeRepair=blade.getEnergy(refining);
            int damageBefore=refining.getOrDefault(DataComponents.DAMAGE,0);
            int repairPoints=nativeRepair(damageBefore,material);
            int levelCost=mods.flammpfeil.slashblade.SlashBladeConfig.REFINE_LEVEL_COST.get();
            var refined=takeAnvilResult(owner,refining,material,levelCost,1);
            var refinedState=BladeStateAccess.of(refined).orElseThrow();
            check(refinedState.getRefine()==1 && refined.getMaxDamage()==originalMax+1,"first refinement did not add exactly one maximum durability");
            int soulGain=Math.min(5000,material.getEnchantmentValue()*10);
            check(refinedState.getKillCount()==1234 && refinedState.getProudSoulCount()==5678+soulGain
                && refinedState.getSlashArtsKey().equals(state.getSlashArtsKey())
                && refined.get(DataComponents.CUSTOM_NAME).equals(stack.get(DataComponents.CUSTOM_NAME)),"refinement lost blade progression/name/SA");
            long repairedEnergy=blade.getEnergy(refined);blade.reconcile(refined);
            long expectedRepair=Math.min(blade.getMaxEnergy(),beforeRepair+roundedEnergy(repairPoints,blade.getMaxEnergy(),originalMax+1));
            check(repairedEnergy==expectedRepair && blade.getEnergy(refined)==expectedRepair,"refinement repair EU did not settle exactly once");
            results.put("anvil_refine_repair",java.util.Map.of("damage_before",damageBefore,"repaired_points",repairPoints,"energy_before",beforeRepair,"energy_after",repairedEnergy,"capacity",blade.getMaxEnergy(),"max_damage",originalMax+1));
            int materialCap=Math.max(10,material.getEnchantmentValue());
            refinedState.setRefine(materialCap);refinedState.setMaxDamage(originalMax+Math.min(200,materialCap));
            int cappedMax=refined.getMaxDamage();
            for(int repeat=0;repeat<3;repeat++) {
                blade.setEnergy(refined,blade.getMaxEnergy()/2);
                int beforeSouls=BladeStateAccess.of(refined).orElseThrow().getProudSoulCount();
                long expected=Math.min(blade.getMaxEnergy(),blade.getEnergy(refined)
                    +roundedEnergy(nativeRepair(refined.getOrDefault(DataComponents.DAMAGE,0),material),blade.getMaxEnergy(),cappedMax));
                refined=takeAnvilResult(owner,refined,material,levelCost,1);
                var cappedState=BladeStateAccess.of(refined).orElseThrow();
                check(cappedState.getRefine()==materialCap && refined.getMaxDamage()==cappedMax
                    && cappedState.getProudSoulCount()==beforeSouls && blade.getEnergy(refined)==expected,
                    "repair at material refine cap changed refine, souls, maximum durability or exact EU");
            }
            results.put("anvil_refine_zero_to_one_and_material_cap",true);
            results.put("anvil_exact_souls_energy_material_and_xp",true);
            bookGrindstoneAndMending(world,owner,stack,results);
            if(legacyRules)LegacyPresence.modern(owner,false);

            stack.set(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
            owner.setItemSlot(EquipmentSlot.MAINHAND,stack);
            for(boolean mining:List.of(false,true))for(int cycle=0;cycle<3;cycle++) {
                blade.setEnergy(stack,blade.getMaxEnergy());
                check(!state.isBroken(),"recharge did not restore blade");
                blade.setEnergy(stack,1);
                int souls=state.getProudSoulCount();
                if(mining)blade.mineBlock(stack,world,Blocks.STONE.defaultBlockState(),owner.blockPosition(),owner);
                else blade.hurtEnemy(stack,target,owner);
                blade.reconcile(stack);
                check(!stack.isEmpty() && blade.getEnergy(stack)==0 && state.isBroken(),"terminal wear lost blade or left energy");
                check(state.getProudSoulCount()==souls,"battery exhaustion changed proud souls");
                check(world.getEntitiesOfClass(ItemEntity.class,owner.getBoundingBox().inflate(8)).stream()
                    .noneMatch(e->!existing.contains(e.getUUID())),"battery exhaustion spawned proud-soul loot");
                if(mining)blade.mineBlock(stack,world,Blocks.STONE.defaultBlockState(),owner.blockPosition(),owner);
                else blade.hurtEnemy(stack,target,owner);
                check(!stack.isEmpty() && blade.getEnergy(stack)==0,"zero-energy repeat destroyed blade");
            }
            blade.setEnergy(stack,0);
            long recovery=blade.recoveryEnergy(stack);
            blade.addEnergy(stack,recovery-1);
            check(state.isBroken(),"broken blade recovered below one durability quantum");
            blade.addEnergy(stack,1);
            check(!state.isBroken(),"broken blade did not recover at one durability quantum");
            state.setSealed(true);blade.setEnergy(stack,0);blade.addEnergy(stack,recovery);
            check(state.isSealed() && state.isBroken(),"recharge removed sealed state");
            results.put("real_hit_mine_exhaustion_no_loot_and_recovery",true);
            state.setSealed(false);
            stack.enchant(world.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING),12);
            world.getRandom().setSeed(783971L);
            int saved=0,spent=0;
            for(int hit=0;hit<128;hit++) {
                blade.setEnergy(stack,1);blade.hurtEnemy(stack,target,owner);
                if(blade.getEnergy(stack)==1)saved++;else if(blade.getEnergy(stack)==0)spent++;
                else throw new AssertionError("terminal Unbreaking produced an invalid energy value");
            }
            check(saved>0 && spent>0 && !stack.isEmpty(),"terminal wear ignored Unbreaking or never consumed energy");
            owner.setGameMode(net.minecraft.world.level.GameType.CREATIVE);blade.setEnergy(stack,1);
            blade.hurtEnemy(stack,target,owner);
            check(blade.getEnergy(stack)==1,"creative terminal hit spent durability energy");
            results.put("terminal_unbreaking_and_creative_wear",Map.of("preserved",saved,"spent",spent));
        } finally {
            var added=new ArrayList<Entity>();world.getAllEntities().forEach(e->{if(!existing.contains(e.getUUID()))added.add(e);});
            added.forEach(Entity::discard);owner.discard();target.discard();
        }
    }
    /** Resharped 2.2.3 repairs half the material's enchantment value per item; earlier versions always repaired fully. */
    private static int nativeRepair(int damage,ItemStack material) {
        var version=net.neoforged.fml.ModList.get().getModContainerById("slashblade").orElseThrow().getModInfo().getVersion();
        boolean limited=version.compareTo(new org.apache.maven.artifact.versioning.DefaultArtifactVersion("2.2.3"))>=0;
        return limited?Math.min(damage,Math.max(1,material.getEnchantmentValue()/2)):damage;
    }
    /** The 1.7.10 anvil repairs 60% of the maximum per ingot and grants 400 souls; the repair must settle in EU once. */
    private static void legacyRefinement(net.minecraft.server.level.ServerPlayer owner,ItemStack source,ItemStack material,Map<String,Object> results) {
        var input=source.copy();var blade=(ElectricBladeItem)input.getItem();
        input.set(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
        var before=BladeStateAccess.of(input).orElseThrow();before.setRefine(0);before.setMaxDamage(blade.spec().durability());
        blade.setEnergy(input,blade.getMaxEnergy()/4);
        long energy=blade.getEnergy(input);int damage=input.getOrDefault(DataComponents.DAMAGE,0),souls=before.getProudSoulCount();
        var output=takeAnvilResult(owner,input,material,3,1);
        var after=BladeStateAccess.of(output).orElseThrow();
        long settled=blade.getEnergy(output);blade.reconcile(output);
        // The repair is sized before this module raises the maximum by the refinement step.
        int repaired=Math.min(damage,(int)(input.getMaxDamage()*0.6f));
        long expected=Math.min(blade.getMaxEnergy(),energy+roundedEnergy(repaired,blade.getMaxEnergy(),output.getMaxDamage()));
        var observation=Map.of("energy_before",energy,"energy_after",settled,"energy_expected",expected,"damage_before",damage,
            "maximum",output.getMaxDamage(),"refine",after.getRefine(),"souls_gained",after.getProudSoulCount()-souls);
        results.put("legacy_anvil_refine",observation);
        check(after.getRefine()==1 && after.getProudSoulCount()==souls+400 && after.getKillCount()==before.getKillCount(),
            "legacy refinement changed blade progression: "+observation);
        check(settled>energy && settled==expected && blade.getEnergy(output)==settled,"legacy refinement did not settle repair EU exactly once: "+observation);
    }
    private static ItemStack takeAnvilResult(net.minecraft.server.level.ServerPlayer owner,ItemStack blade,ItemStack material,int expectedLevels,int expectedMaterials) {
        var menu=new AnvilMenu(2,owner.getInventory());
        menu.getSlot(0).set(blade.copy());menu.getSlot(1).set(material.copy());
        // The real anvil screen fills its name field from the left stack. Leaving this
        // null would request removing an existing custom name and add a rename level.
        if(blade.has(DataComponents.CUSTOM_NAME)) menu.setItemName(blade.getHoverName().getString());
        menu.createResult();
        var slot=menu.getSlot(2);
        check(!slot.getItem().isEmpty() && slot.mayPickup(owner),"refinement anvil result unavailable");
        check(menu.getCost()==expectedLevels,"anvil quoted experience cost differs from the material/book rule: expected "
            +expectedLevels+", actual "+menu.getCost());
        var preview=slot.getItem().save(owner.registryAccess());
        int levels=owner.experienceLevel;
        var result=slot.remove(1);slot.onTake(owner,result);
        check(owner.experienceLevel==levels-expectedLevels,"anvil did not debit the exact experience levels");
        check(menu.getSlot(0).getItem().isEmpty() && menu.getSlot(1).getItem().getCount()==material.getCount()-expectedMaterials,
            "anvil did not consume the exact blade/material count");
        check(preview.equals(result.save(owner.registryAccess())),"anvil take differed from its preview");
        return result;
    }

    private static long roundedEnergy(int wear,long capacity,int durability) {
        return ((long)wear*capacity+durability-1L)/durability;
    }

    private static void finalWearContracts(ServerLevel world,net.minecraft.server.level.ServerPlayer owner,Map<String,Object> results) {
        var enchantments=world.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        for(boolean withoutEntity:List.of(false,true)) {
            LivingEntity context=withoutEntity?null:owner;
            for(String effect:List.of("wear_increase","wear_reduce","wear_zero")) {
                var stack=SISlashBlade.BLADES.get("trblade_first").get().getDefaultInstance();
                var blade=(ElectricBladeItem)stack.getItem();
                stack.set(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
                stack.set(DataComponents.CUSTOM_NAME,Component.literal("wear-context"));
                stack.enchant(enchantments.getOrThrow(ResourceKey.create(Registries.ENCHANTMENT,
                    ResourceLocation.fromNamespaceAndPath("si_slashblade_contracts",effect))),1);
                int requested=effect.equals("wear_increase")?1:10;
                int finalWear=switch(effect) {case "wear_increase" -> 141;case "wear_reduce" -> 5;default -> 0;};
                for(long start:List.of(blade.getMaxEnergy(),1L,0L)) {
                    blade.setEnergy(stack,start);
                    var state=BladeStateAccess.of(stack).orElseThrow();state.setProudSoulCount(4567);
                    var broken=new AtomicInteger();
                    stack.hurtAndBreak(requested,world,context,item->broken.incrementAndGet());
                    long expected=Math.max(0,start-roundedEnergy(finalWear,blade.getMaxEnergy(),stack.getMaxDamage()));
                    check(stack.getCount()==1 && broken.get()==0 && state.getProudSoulCount()==4567,
                        "adjusted wear physically broke the blade or changed souls: "+effect+" / "+withoutEntity);
                    check(blade.getEnergy(stack)==expected,"final adjusted wear charged wrong EU: "+effect+" / "+withoutEntity);
                    long settled=blade.getEnergy(stack);blade.reconcile(stack);
                    check(blade.getEnergy(stack)==settled,"final adjusted wear settled twice");
                }
                if(effect.equals("wear_increase")) {
                    stack.set(DataComponents.CUSTOM_NAME,Component.literal("different-tool-context"));
                    blade.setEnergy(stack,blade.getMaxEnergy());
                    stack.hurtAndBreak(1,world,context,item->{throw new AssertionError("unmatched wear context broke blade");});
                    check(blade.getEnergy(stack)==blade.getMaxEnergy()-roundedEnergy(1,blade.getMaxEnergy(),stack.getMaxDamage()),
                        "item_damage condition ignored the actual stack context");
                }
            }

            var randomStack=SISlashBlade.BLADES.get("trblade_first").get().getDefaultInstance();
            var blade=(ElectricBladeItem)randomStack.getItem();
            randomStack.set(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
            randomStack.enchant(enchantments.getOrThrow(Enchantments.UNBREAKING),12);
            int preserved=0,consumed=0;
            for(int sample=0;sample<128;sample++) {
                long seed=783971L+sample*7919L;
                blade.setEnergy(randomStack,sample%2==0?1:blade.getMaxEnergy());
                long initial=blade.getEnergy(randomStack);
                world.getRandom().setSeed(seed);
                int wear=EnchantmentHelper.processDurabilityChange(world,randomStack,1);
                long expectedNext=world.getRandom().nextLong();
                world.getRandom().setSeed(seed);
                randomStack.hurtAndBreak(1,world,context,item->{throw new AssertionError("Unbreaking broke electric blade");});
                long actualNext=world.getRandom().nextLong();
                if(LegacyPresence.active(context)) {
                    // The 1.7.10 rule rolls the holder's own random; the level seed cannot predict its outcome.
                    long left=blade.getEnergy(randomStack);
                    check(left==initial || left==Math.max(0,initial-roundedEnergy(1,blade.getMaxEnergy(),randomStack.getMaxDamage())),
                        "legacy Unbreaking wear charged a partial or repeated EU amount");
                    if(left==initial)preserved++;else consumed++;
                    continue;
                }
                check(actualNext==expectedNext,"Unbreaking RNG was not consumed exactly once");
                check(blade.getEnergy(randomStack)==Math.max(0,initial-roundedEnergy(wear,blade.getMaxEnergy(),randomStack.getMaxDamage())),
                    "Unbreaking final wear disagreed with the seeded native pipeline");
                if(wear==0)preserved++;else consumed++;
            }
            check(preserved>0 && consumed>0,"seeded Unbreaking did not cover both outcomes");
        }
        var ordinary=Items.DIAMOND_SWORD.getDefaultInstance();
        var breakCalls=new AtomicInteger();
        ordinary.hurtAndBreak(ordinary.getMaxDamage(),world,(LivingEntity)null,item->breakCalls.incrementAndGet());
        check(ordinary.isEmpty() && breakCalls.get()==1,"electric adapter changed vanilla non-electric breakage");
        Locale previous=Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            // Exercise the actual registration-property factory without constructing an
            // unregistered Item after BuiltInRegistries has frozen its intrusive holders.
            var factory=ElectricBladeItem.class.getDeclaredMethod("properties",BladeSpec.class);
            factory.setAccessible(true);
            check(factory.invoke(null,BladeSpec.ALL.getFirst()) instanceof net.minecraft.world.item.Item.Properties,
                "Turkish locale failed blade properties");
        } catch(ReflectiveOperationException failure) {
            throw new AssertionError("Turkish locale registration properties failed",failure);
        } finally {Locale.setDefault(previous);}
        results.put("final_wear_increase_reduce_zero_and_null_entity",true);
        results.put("final_wear_native_unbreaking_exactly_once",true);
        results.put("final_wear_non_electric_and_turkish_locale",true);
    }

    private static void bookGrindstoneAndMending(ServerLevel world,net.minecraft.server.level.ServerPlayer owner,ItemStack original,Map<String,Object> results) {
        var failures=new ArrayList<String>();
        runStateCase("anvil_book_state_preservation",results,failures,()->bookContract(world,owner,original));
        runStateCase("single_grindstone_state_and_input_consumption",results,failures,()->grindstoneContract(world,owner,original));
        runStateCase("real_xp_orb_mending_exact_energy_once",results,failures,()->mendingContract(world,owner,original));
        runStateCase("same_tick_maximum_reduction_mending_and_cancel",results,failures,()->maximumReductionMendingContract(world,owner,original));
        if(!failures.isEmpty()) {
            results.put("item_state_interaction_failures",failures);
            throw new AssertionError("item state interactions failed: "+failures);
        }
        results.put("anvil_book_and_single_grindstone_state_preservation",true);
    }

    private static void runStateCase(String name,Map<String,Object> results,List<String> failures,Runnable scenario) {
        try {scenario.run();results.put(name,true);}
        catch(AssertionError | RuntimeException failure) {
            results.put(name,false);failures.add(name+": "+failure);failure.printStackTrace();
        }
    }

    private static void bookContract(ServerLevel world,net.minecraft.server.level.ServerPlayer owner,ItemStack original) {
        var enchantments=world.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var input=original.copy();
        input.set(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
        input.remove(DataComponents.REPAIR_COST);
        LegacyPresence.bind(input,owner);
        var book=Items.ENCHANTED_BOOK.getDefaultInstance();
        var bookEnchantments=new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        bookEnchantments.set(enchantments.getOrThrow(Enchantments.SHARPNESS),1);
        book.set(DataComponents.STORED_ENCHANTMENTS,bookEnchantments.toImmutable());
        var enchanted=takeAnvilResult(owner,input,book,1,1);
        check(EnchantmentHelper.getItemEnchantmentLevel(enchantments.getOrThrow(Enchantments.SHARPNESS),enchanted)==1,
            "anvil book failed to apply Sharpness I");
        var expected=input.copy();
        expected.set(DataComponents.ENCHANTMENTS,enchanted.getOrDefault(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY));
        expected.set(DataComponents.REPAIR_COST,enchanted.getOrDefault(DataComponents.REPAIR_COST,0));
        check(ItemStack.matches(expected,enchanted),"anvil book changed energy or blade progression beyond enchantments/repair cost");
    }

    private static void grindstoneContract(ServerLevel world,net.minecraft.server.level.ServerPlayer owner,ItemStack original) {
        var enchantments=world.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var enchanted=original.copy();enchanted.set(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
        enchanted.enchant(enchantments.getOrThrow(Enchantments.SHARPNESS),1);
        enchanted.set(DataComponents.REPAIR_COST,1);
        // NeoForge settles input consumption inside ContainerLevelAccess.execute; the
        // default constructor's NULL access can only serve a preview, not a real take.
        var grindstone=new GrindstoneMenu(3,owner.getInventory(),ContainerLevelAccess.create(world,owner.blockPosition()));
        grindstone.getSlot(0).set(enchanted.copy());grindstone.slotsChanged(grindstone.getSlot(0).container);
        var output=grindstone.getSlot(2);
        check(!output.getItem().isEmpty() && output.mayPickup(owner),"single-blade grindstone result unavailable");
        var ground=output.remove(1);output.onTake(owner,ground);
        var expected=enchanted.copy();expected.set(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);expected.set(DataComponents.REPAIR_COST,0);
        check(ItemStack.matches(expected,ground),"single-blade grindstone changed components: expected "
            +expected.save(world.registryAccess())+", actual "+ground.save(world.registryAccess()));
        check(grindstone.getSlot(0).getItem().isEmpty() && grindstone.getSlot(1).getItem().isEmpty(),
            "single-blade grindstone did not consume its input");
    }

    private static void mendingContract(ServerLevel world,net.minecraft.server.level.ServerPlayer owner,ItemStack original) {
        var blade=(ElectricBladeItem)original.getItem();
        var enchantments=world.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        owner.getInventory().clearContent();
        var mending=original.copy();mending.set(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
        mending.enchant(enchantments.getOrThrow(Enchantments.MENDING),1);
        blade.setEnergy(mending,blade.getMaxEnergy()/2);
        owner.setItemSlot(EquipmentSlot.MAINHAND,mending);
        var before=BladeStateAccess.getDataOrDefault(mending);
        long beforeEnergy=blade.getEnergy(mending);int damage=mending.getDamageValue();
        int totalXp=owner.totalExperience;
        int orbValue=3;
        var orb=new ExperienceOrb(world,owner.getX(),owner.getY(),owner.getZ(),orbValue);
        check(world.addFreshEntity(orb),"Mending XP-orb fixture registration failed");
        owner.takeXpDelay=0;
        orb.playerTouch(owner);
        int restored=orbValue*2;
        check(orb.isRemoved() && mending.getDamageValue()==damage-restored && owner.totalExperience==totalXp,
            "real XP-orb Mending did not spend exactly three XP for six durability");
        long expectedEnergy=Math.min(blade.getMaxEnergy(),beforeEnergy+roundedEnergy(restored,blade.getMaxEnergy(),mending.getMaxDamage()));
        check(blade.getEnergy(mending)==expectedEnergy,"Mending did not restore precise EU");
        blade.reconcile(mending);var saved=mending.save(world.registryAccess());blade.reconcile(mending);
        check(blade.getEnergy(mending)==expectedEnergy && saved.equals(mending.save(world.registryAccess())),"Mending settled more than once");
        check(before.equals(BladeStateAccess.getDataOrDefault(mending)),"Mending changed blade progression or SA");
        owner.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);owner.takeXpDelay=0;
    }

    private static void maximumReductionMendingContract(ServerLevel world,net.minecraft.server.level.ServerPlayer owner,ItemStack original) {
        owner.getInventory().clearContent();
        var stack=original.copy();var blade=(ElectricBladeItem)stack.getItem();
        stack.set(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
        stack.enchant(world.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.MENDING),1);
        stack.set(DataComponents.MAX_DAMAGE,141);blade.setEnergy(stack,0);
        check(stack.getOrDefault(DataComponents.DAMAGE,0)==140 && blade.getMaxEnergy()==30000,
            "maximum/Mending fixture no longer represents the approved initial blade");
        stack.set(DataComponents.MAX_DAMAGE,100);
        owner.setItemSlot(EquipmentSlot.MAINHAND,stack);owner.takeXpDelay=0;
        var orb=new ExperienceOrb(world,owner.getX(),owner.getY(),owner.getZ(),3);
        check(world.addFreshEntity(orb),"maximum/Mending XP-orb registration failed");
        var before=stack.save(world.registryAccess());int xp=owner.totalExperience;
        int[] canceled={0};
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.player.PlayerXpEvent.PickupXp> cancel=event->{
            if(event.getEntity()==owner && event.getOrb()==orb){canceled[0]++;event.setCanceled(true);}
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST,cancel);
        try {
            orb.playerTouch(owner);
            check(canceled[0]==1 && !orb.isRemoved() && owner.takeXpDelay==0 && owner.totalExperience==xp,
                "canceled XP pickup still consumed the orb or XP");
            check(before.equals(stack.save(world.registryAccess())),"canceled XP pickup rewrote blade components");
        } finally {net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(cancel);}
        try {
            // No inventory tick or manual reconciliation occurs between MAX mutation
            // and the allowed real pickup. The production event adapter must normalize it.
            orb.playerTouch(owner);
            check(orb.isRemoved() && owner.totalExperience==xp && stack.getDamageValue()==93,
                "same-tick maximum reduction did not repair exactly six canonical durability points");
            check(blade.getEnergy(stack)==1800,"maximum clamp was incorrectly credited as Mending EU");
            blade.reconcile(stack);
            check(blade.getEnergy(stack)==1800 && !BladeStateAccess.of(stack).orElseThrow().isBroken(),
                "same-tick Mending reconciliation changed exact EU or failed recovery");
            var settled=stack.save(world.registryAccess());blade.reconcile(stack);
            check(settled.equals(stack.save(world.registryAccess())),"same-tick Mending was settled twice");
        } finally {
            orb.discard();owner.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);owner.takeXpDelay=0;
        }
    }
}
