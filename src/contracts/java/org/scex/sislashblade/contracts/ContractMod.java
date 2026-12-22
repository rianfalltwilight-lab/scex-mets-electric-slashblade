package org.scex.sislashblade.contracts;

import com.google.gson.GsonBuilder;
import com.miophas.singularity_iteration.core.api.MioIcifAPI;
import com.miophas.singularity_iteration.core.api.capability.IMioIcifCapabilities;
import com.miophas.singularity_iteration.core.prefab.blockentity.AbstractEnergyStorageBlockEntity;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.registry.SlashArtsRegistry;
import mods.flammpfeil.slashblade.registry.SpecialEffectsRegistry;
import mods.flammpfeil.slashblade.registry.slashblade.SlashBladeDefinition;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import mods.flammpfeil.slashblade.recipe.SlashBladeShapedRecipe;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.scex.sislashblade.BladeSpec;
import org.scex.sislashblade.ElectricBladeItem;
import org.scex.sislashblade.SISlashBlade;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;

/** Separate, non-shipped integration harness. Does not claim client or multiplayer acceptance. */
@Mod("si_slashblade_contracts")
public final class ContractMod {
    public ContractMod() { NeoForge.EVENT_BUS.addListener(this::started); }
    private void started(ServerStartedEvent event) {
        var server=event.getServer();
        var results=new LinkedHashMap<String,Object>();
        var passed=new ArrayList<String>();
        org.scex.sislashblade.validation.RunEvidence evidence=null;
        results.put("scope","registry, recipe presence, SI API accounting and serialized item state; not client acceptance");
        try {
            evidence=org.scex.sislashblade.validation.RunEvidence.begin(server.getServerDirectory(),"contracts");
            if(Boolean.getBoolean("scex.contracts.legacyWearOnly")) {
                results.put("scope","targeted final EU wear: optional legacy route and native modern route; not full contracts or client acceptance");
                LegacyWearContracts.run(server.overworld(),results);
                results.put("success",true);
                return;
            }
            var access=server.registryAccess();
            var definitions=access.lookupOrThrow(SlashBladeDefinition.REGISTRY_KEY);
            org.scex.sislashblade.validation.ApprovedDefaults.inventory(BladeSpec.ALL);
            for(BladeSpec spec:BladeSpec.ALL) {
                var key=ResourceKey.create(SlashBladeDefinition.REGISTRY_KEY,SISlashBlade.id("legacy/"+spec.id()));
                ItemStack stack=definitions.getOrThrow(key).value().getBlade(access);
                org.scex.sislashblade.validation.ApprovedDefaults.blade(spec,stack);
                require(stack.getItem() instanceof ElectricBladeItem,"wrong item class: "+spec.id());
                var blade=(ElectricBladeItem)stack.getItem();
                var state=BladeStateAccess.of(stack).orElseThrow();
                require(state.getMaxDamage()==spec.durability(),"durability: "+spec.id());
                require(state.getBaseAttackModifier()==spec.attack(),"attack: "+spec.id());
                require(stack.isEnchanted(),"missing enchantments: "+spec.id());
                for(var enchantment:java.util.List.of(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING,net.minecraft.world.item.enchantment.Enchantments.SHARPNESS))
                    require(stack.supportsEnchantment(access.lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(enchantment)),
                        "missing sword enchantment support/tag: "+spec.id()+" / "+enchantment.location());
                require(SlashArtsRegistry.REGISTRY.containsKey(state.getSlashArtsKey()),"unregistered SA: "+spec.id());
                for(var effect:state.getSpecialEffects()) require(SpecialEffectsRegistry.REGISTRY.containsKey(effect),"unregistered effect");
                if(org.scex.sislashblade.RecipeConfig.ENABLED.get()) {
                require(server.getRecipeManager().byKey(SISlashBlade.id(spec.id())).isPresent(),"recipe missing: "+spec.id());
                var recipe=(SlashBladeShapedRecipe)server.getRecipeManager().byKey(SISlashBlade.id(spec.id())).orElseThrow().value();
                var inputs=new ArrayList<ItemStack>();
                for(var ingredient:recipe.getIngredients()) inputs.add(ingredient.isEmpty()?ItemStack.EMPTY:ingredient.getItems()[0].copy());
                var grid=CraftingInput.of(recipe.getWidth(),recipe.getHeight(),inputs);
                require(recipe.matches(grid,server.overworld()),"recipe minimum input rejected: "+spec.id());
                int totalKills=0,totalSouls=0,expectedRefine=state.getRefine();
                long inheritedEnergy=0;
                var inheritedName=net.minecraft.network.chat.Component.literal("升级保留铭文");
                boolean sumRefine=mods.flammpfeil.slashblade.SlashBladeConfig.DO_CRAFTING_SUM_REFINE.get();
                for(int slot=0;slot<inputs.size();slot++) {
                    var ingredientState=BladeStateAccess.of(inputs.get(slot));
                    if(ingredientState.isEmpty()) continue;
                    org.scex.sislashblade.validation.ApprovedDefaults.ingredient(spec.id(),inputs.get(slot),recipe,grid,server.overworld());
                    var required=ingredientState.orElseThrow();
                    int kills=required.getKillCount(),souls=required.getProudSoulCount(),refine=required.getRefine();
                    if(kills>0) {
                        required.setKillCount(kills-1);
                        require(!recipe.matches(grid,server.overworld()),"kill gate bypass: "+spec.id());
                        required.setKillCount(kills);
                    }
                    if(souls>0) {
                        required.setProudSoulCount(souls-1);
                        require(!recipe.matches(grid,server.overworld()),"soul gate bypass: "+spec.id());
                        required.setProudSoulCount(souls);
                    }
                    if(refine>0) {
                        required.setRefine(refine-1);
                        require(!recipe.matches(grid,server.overworld()),"refine gate bypass: "+spec.id());
                        required.setRefine(refine);
                    }
                    required.setKillCount(kills+17);required.setProudSoulCount(souls+23);
                    required.setRefine(refine+3);
                    expectedRefine=sumRefine?expectedRefine+refine+3:Math.max(expectedRefine,refine+3);
                    inputs.get(slot).set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,inheritedName);
                    inputs.get(slot).enchant(access.lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                        .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING),13);
                    required.setSlashArtsKey(net.minecraft.resources.ResourceLocation.parse("slashblade:judgement_cut"));
                    if(inputs.get(slot).getItem() instanceof ElectricBladeItem previous) {
                        previous.setEnergy(inputs.get(slot),123);
                        inheritedEnergy+=123;
                    }
                    totalKills+=kills+17;totalSouls+=souls+23;
                }
                require(recipe.matches(grid,server.overworld()),"enriched upgrade fixture no longer matches: "+spec.id());
                var crafted=recipe.assemble(grid,access);
                require(crafted.getItem()==stack.getItem() && crafted.isEnchanted(),"wrong crafted blade/enchantments");
                var craftedState=BladeStateAccess.of(crafted).orElseThrow();
                require(craftedState.getKillCount()==state.getKillCount()+totalKills,"lost inherited kills");
                require(craftedState.getProudSoulCount()==state.getProudSoulCount()+totalSouls,"lost inherited souls");
                require(craftedState.getRefine()==expectedRefine,"lost inherited refine");
                require(inheritedName.equals(crafted.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME)),"lost upgrade custom name");
                require(craftedState.getSlashArtsKey().equals(state.getSlashArtsKey()),"upgrade did not use the new blade SA");
                require(blade.getEnergy(crafted)==Math.min(inheritedEnergy,blade.getMaxEnergy()),"upgrade minted or lost EU");
                require(net.minecraft.world.item.enchantment.EnchantmentHelper.getItemEnchantmentLevel(
                    access.lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING),crafted)==13,
                    "upgrade clamped inherited overlevel enchantment: "+spec.id());
                if(spec.id().equals("bloodrev_extra") || spec.id().equals("craftrev_extra"))
                    for(var enchantment:java.util.List.of(net.minecraft.world.item.enchantment.Enchantments.POWER,net.minecraft.world.item.enchantment.Enchantments.SHARPNESS))
                        require(net.minecraft.world.item.enchantment.EnchantmentHelper.getItemEnchantmentLevel(
                            access.lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(enchantment),crafted)>=12,"upgrade clamped default XII enchantment");
                } else require(server.getRecipeManager().byKey(SISlashBlade.id(spec.id())).isEmpty(),"disabled recipe still loaded");
                var electric=stack.getCapability(IMioIcifCapabilities.ELECTRIC_ITEM);
                require(electric!=null,"electric capability missing");
                blade.setEnergy(stack,0);
                for(int i=0;i<100;i++) {
                    require(blade.addEnergy(stack,1)==1,"small packet loss");
                    blade.reconcile(stack);
                    if(i%10==9) stack=ItemStack.parse(access,stack.save(access)).orElseThrow();
                    blade.reconcile(stack);
                    require(blade.getEnergy(stack)==i+1,"small packet reconcile/save round trip: "+spec.id());
                }
                require(blade.getEnergy(stack)==100,"EU packet conservation");
                var saved=stack.save(access);
                ItemStack restored=ItemStack.parse(access,saved).orElseThrow();
                require(blade.getEnergy(restored)==100,"serialized EU mismatch");
                require(BladeStateAccess.of(restored).orElseThrow().getSlashArtsKey().equals(state.getSlashArtsKey()),"serialized SA mismatch");
                var before=restored.save(access);
                long simulated=electric.charge(restored,50,spec.tier(),false,true);
                require(simulated==50 && before.equals(restored.save(access)),"charge simulate mutated data");
                require(!electric.canProvideEnergy(restored) && electric.discharge(restored,50,spec.tier(),true,true,false)==0,"external discharge capability");
                var itemApi=MioIcifAPI.instance().getItemAPI();
                require(itemApi.isBattery(restored),"SI charger recognition");
                require(itemApi.dischargeBattery(restored,50,true)==0 && itemApi.dischargeBattery(restored,50,false)==0,"SI external-discharge guard");
                require(blade.getEnergy(restored)==100,"external extraction changed energy");
                require(itemApi.chargeBattery(restored,50,false)==50 && blade.getEnergy(restored)==150,"SI charger accounting");
                require(blade.spend(restored,150) && blade.getEnergy(restored)==0,"atomic spend");
                require(!blade.spend(restored,1) && !restored.isEmpty(),"empty blade persistence");
                blade.setEnergy(restored,spec.capacity());
                restored.setDamageValue(1);
                var pending=restored.save(access);
                long expected=spec.capacity()-(spec.capacity()+spec.durability()-1)/spec.durability();
                require(blade.getEnergy(restored)==expected,"pending durability cost");
                long preview=electric.charge(restored,spec.capacity(),spec.tier(),true,true);
                require(pending.equals(restored.save(access)),"pending-damage simulation mutated state");
                require(preview==spec.capacity()-expected,"pending-damage simulation amount");
                require(electric.charge(restored,spec.capacity(),spec.tier(),true,false)==preview,"simulation/commit mismatch");
                require(blade.getEnergy(restored)==spec.capacity() && restored.getDamageValue()==0,"pending damage recharge");
                var boundary=stack.copy();boundary.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS,net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
                var damageOwner=net.minecraft.world.entity.EntityType.ZOMBIE.create(server.overworld());
                damageOwner.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,boundary);
                blade.setEnergy(boundary,0);
                boundary.hurtAndBreak(1,damageOwner,net.minecraft.world.entity.EquipmentSlot.MAINHAND);
                require(!boundary.isEmpty() && blade.getEnergy(boundary)==0,"empty blade gained EU or disappeared on native hit: "+spec.id());
                blade.setEnergy(boundary,1);
                boundary.hurtAndBreak(1,damageOwner,net.minecraft.world.entity.EquipmentSlot.MAINHAND);
                require(!boundary.isEmpty() && blade.getEnergy(boundary)==0,"last EU did not exhaust on native hit: "+spec.id());
                passed.add(spec.id());
            }
            results.put("success",true);
            results.put("recipes_enabled",org.scex.sislashblade.RecipeConfig.ENABLED.get());
            var world=server.overworld();
            var owner=net.minecraft.world.entity.EntityType.ZOMBIE.create(world);
            var target=net.minecraft.world.entity.EntityType.ZOMBIE.create(world);
            require(owner!=null && target!=null,"test entity creation");
            owner.setPos(world.getSharedSpawnPos().getCenter());target.setPos(owner.position().add(1,0,0));
            require(world.addFreshEntity(owner) && world.addFreshEntity(target),"test entity registration");
            try {
                var launchBlade=net.minecraft.core.registries.BuiltInRegistries.ITEM.get(SISlashBlade.id("trblade_first")).getDefaultInstance();
                owner.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,launchBlade);
                var sword=new org.scex.sislashblade.combat.ParticleSword(org.scex.sislashblade.combat.RevolutionArts.SWORD.get(),world);
                sword.setOwner(owner);sword.configure(target,2,45);
                var dimension=new org.scex.sislashblade.combat.DimensionField(org.scex.sislashblade.combat.FoxArts.DIMENSION.get(),world);
                dimension.setOwner(owner);
                var field=new org.scex.sislashblade.combat.BladeField(org.scex.sislashblade.combat.FoxArts.FIELD.get(),world);
                field.setOwner(owner);field.configure("kinetic",0.5);
                var drive=new org.scex.sislashblade.combat.LegacyDrive(org.scex.sislashblade.combat.RevolutionArts.DRIVE.get(),world);
                drive.setOwner(owner);
                for(var projectile:java.util.List.of(sword,dimension,field,drive)) {
                    var tag=new net.minecraft.nbt.CompoundTag();
                    require(projectile.save(tag),"projectile save");
                    var restored=net.minecraft.world.entity.EntityType.loadEntityRecursive(tag,world,entity->entity);
                    require(restored instanceof net.minecraft.world.entity.projectile.Projectile,"projectile reload");
                    require(((net.minecraft.world.entity.projectile.Projectile)restored).getOwner()==owner,"projectile owner lost after reload");
                }
                results.put("projectile_owner_reload",true);
                owner.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND,launchBlade);
                owner.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,
                    net.minecraft.core.registries.BuiltInRegistries.ITEM.get(SISlashBlade.id("trblade_first")).getDefaultInstance());
                var replacement=owner.getMainHandItem();
                sword.setDamage(2);sword.setPos(target.position());
                sword.doForceHitEntity(target);
                require(sword.isRemoved() && target.getHealth()<target.getMaxHealth(),"sword hit damage/removal");
                require(target.getHealth()==target.getMaxHealth()-3,"direct hit plus shatter must deal 2+1 damage");
                require(launchBlade.getDamageValue()==2 && replacement.getDamageValue()==0,"projectile charged replacement blade");
                float afterHit=target.getHealth();sword.tick();
                require(target.getHealth()==afterHit,"removed sword repeated shatter");
                testSwordExpiry(world,owner,target,results);
                testMissingSwordSource(world,owner,target,results);
                require(target.hasEffect(net.minecraft.world.effect.MobEffects.WITHER),"non-burst wither missing");
                target.removeAllEffects();target.setHealth(target.getMaxHealth());target.invulnerableTime=0;
                dimension.setPos(target.position());dimension.setDamage(100000);dimension.setLifetime(40);dimension.setIsCritical(true);
                dimension.tick();dimension.tick();
                require(target.getHealth()==target.getMaxHealth()-1,"legacy AP should not apply modern attack multiplier");
                dimension.tick();
                require(target.getHealth()<target.getMaxHealth()-1 && target.getDeltaMovement().lengthSqr()>0,"dimension pull/damage");
                target.setHealth(target.getMaxHealth());target.invulnerableTime=0;
                owner.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE).setBaseValue(100);
                drive.setDamage(2);drive.doForceHitEntity(target);
                require(target.getHealth()==target.getMaxHealth()-2,"legacy drive damage was multiplied by owner attack");
                results.put("direct_entity_combat_contracts",true);
            } finally {owner.discard();target.discard();}
            if(org.scex.sislashblade.RecipeConfig.ENABLED.get()) {
                var componentRecipe=server.getRecipeManager().byKey(SISlashBlade.id("iridium_reflector_component")).orElseThrow().value();
                var ingredients=componentRecipe.getIngredients();
                require(ingredients.size()==9,"reflector component grid");
                var gridItems=new ArrayList<ItemStack>();for(var ingredient:ingredients) gridItems.add(ingredient.getItems()[0].copy());
                var componentGrid=CraftingInput.of(3,3,gridItems);
                require(((net.minecraft.world.item.crafting.CraftingRecipe)componentRecipe).matches(componentGrid,world),"reflector component recipe");
                require(((net.minecraft.world.item.crafting.CraftingRecipe)componentRecipe).assemble(componentGrid,access).is(SISlashBlade.IRIDIUM_REFLECTOR_COMPONENT.get()),"reflector output");
                results.put("iridium_reflector_component_recipe",true);
            } else {
                require(server.getRecipeManager().byKey(SISlashBlade.id("iridium_reflector_component")).isEmpty(),"disabled reflector recipe remained");
                results.put("iridium_reflector_component_disabled",true);
            }
            var failures=new ArrayList<String>();
            results.put("independent_case_failures",failures);
            runCase("joint_protection",failures,()->JointProtectionContracts.run(world,results));
            runCase("combat",failures,()->CombatContracts.run(world,results));
            runCase("item_safety",failures,()->ItemSafetyContracts.run(world,results));
            runCase("projectile_safety",failures,()->ProjectileSafetyContracts.run(world,results));
            runCase("energy_interactions",failures,()->EnergyInteractionContracts.run(world,results));
            runCase("recipe_presentation",failures,()->RecipePresentationContracts.run(server,results));
            runCase("mfsu_charger",failures,()->{
                testCharger(server);results.put("mfsu_block_entity_charge",true);
            });
            if(!failures.isEmpty())results.put("success",false);
        } catch(Throwable error) {
            results.put("success",false);results.put("failure",error.toString());error.printStackTrace();
        } finally {
            results.put("passed_blades",passed);
            if(evidence!=null)evidence.finish(results);
            try {Files.writeString(Path.of("contract-results.json"),new GsonBuilder().setPrettyPrinting().create().toJson(results));}
            catch(Exception error) {error.printStackTrace();}
            server.execute(()->server.halt(false));
        }
    }
    private static void runCase(String name,java.util.List<String> failures,Runnable test) {
        try {test.run();}
        catch(Throwable error) {failures.add(name+": "+error);error.printStackTrace();}
    }
    private static void testSwordExpiry(net.minecraft.server.level.ServerLevel world,net.minecraft.world.entity.LivingEntity owner,
            net.minecraft.world.entity.LivingEntity target,java.util.Map<String,Object> results) {
        var blade=owner.getMainHandItem();
        var expiry=new org.scex.sislashblade.combat.ParticleSword(org.scex.sislashblade.combat.RevolutionArts.SWORD.get(),world);
        expiry.setOwner(owner);expiry.configure(target,1,1);expiry.setPos(target.position());
        var tag=new net.minecraft.nbt.CompoundTag();require(expiry.save(tag),"expiry sword save");
        var previousOffhand=owner.getOffhandItem();
        try {
        owner.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND,blade);
        var replacement=net.minecraft.core.registries.BuiltInRegistries.ITEM.get(SISlashBlade.id("trblade_first")).getDefaultInstance();
        owner.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,replacement);
        var restored=(org.scex.sislashblade.combat.ParticleSword)net.minecraft.world.entity.EntityType.loadEntityRecursive(tag,world,e->e);
        require(restored!=null,"expiry sword reload");
        float health=target.getHealth();int damage=blade.getDamageValue();
        restored.tick();
        require(restored.isRemoved() && target.getHealth()==health-1,"expiry shatter damage");
        require(blade.getDamageValue()==damage+1 && replacement.getDamageValue()==0,"reloaded sword lost source blade");
        restored.tick();require(target.getHealth()==health-1,"expiry repeated damage");
        var missing=(org.scex.sislashblade.combat.ParticleSword)net.minecraft.world.entity.EntityType.loadEntityRecursive(tag,world,e->e);
        owner.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND,ItemStack.EMPTY);
        missing.tick();
        require(missing.isRemoved() && target.getHealth()==health-1 && replacement.getDamageValue()==0,"missing source substituted another blade");
        results.put("particle_shatter_and_source_blade",true);
        } finally {owner.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND,previousOffhand);}
    }
    private static void testMissingSwordSource(net.minecraft.server.level.ServerLevel world,net.minecraft.world.entity.LivingEntity owner,
            net.minecraft.world.entity.LivingEntity target,java.util.Map<String,Object> results) {
        var removedSource=owner.getMainHandItem();
        var item=(ElectricBladeItem)removedSource.getItem();long beforeEnergy=item.getEnergy(removedSource);
        var sword=new org.scex.sislashblade.combat.ParticleSword(org.scex.sislashblade.combat.RevolutionArts.SWORD.get(),world);
        sword.setOwner(owner);sword.configure(target,0,40);sword.setDamage(2);sword.setPos(target.position());
        var replacement=SISlashBlade.BLADES.get("trblade_first").get().getDefaultInstance();
        long replacementEnergy=((ElectricBladeItem)replacement.getItem()).getEnergy(replacement);
        owner.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,replacement);
        try {
            float health=target.getHealth();sword.doForceHitEntity(target);
            require(sword.isRemoved() && target.getHealth()==health,"removed launch source still dealt direct damage");
            require(item.getEnergy(removedSource)==beforeEnergy && ((ElectricBladeItem)replacement.getItem()).getEnergy(replacement)==replacementEnergy,
                "removed launch source charged detached or replacement blade");
            results.put("particle_removed_source_rejects_direct_hit",true);
        } finally {sword.discard();owner.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,removedSource);}
    }
    private static void require(boolean condition,String message) { if(!condition) throw new AssertionError(message); }
    private static void testCharger(net.minecraft.server.MinecraftServer server) {
        var level=server.overworld();
        // Include the canopy so random forest spawns cannot put the machine in leaves.
        var pos=level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,level.getSharedSpawnPos()).above(4);
        require(level.isEmptyBlock(pos),"charger test needs an empty position");
        var block=net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("mio_icif:wiring/block_mfsu"));
        require(block!=net.minecraft.world.level.block.Blocks.AIR,"MFSU registration missing");
        require(level.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.asLong(pos)),"MFSU fixture needs a ticking chunk");
        for(var spec:BladeSpec.ALL) {
            // The SI EU/item ledger shares a per-tick transfer budget. Each blade gets
            // a fresh real machine instead of resetting a controlled balance by force.
            level.setBlockAndUpdate(pos,block.defaultBlockState());
            try {
                var machine=(AbstractEnergyStorageBlockEntity)level.getBlockEntity(pos);
                require(machine!=null,"MFSU block entity missing");
                var inputSide=java.util.Arrays.stream(net.minecraft.core.Direction.values()).filter(machine::canConsumePowerFromSide).findFirst().orElseThrow();
                var outputSide=java.util.Arrays.stream(net.minecraft.core.Direction.values()).filter(machine::canProvidePowerFromSide).findFirst().orElseThrow();
                var input=level.getCapability(com.miophas.singularity_iteration.core.api.energy.storage.EUApi.SIDED,pos,inputSide);
                var output=level.getCapability(com.miophas.singularity_iteration.core.api.energy.storage.EUApi.SIDED,pos,outputSide);
                require(input!=null && output!=null,"MFSU sided EU capabilities missing");
                long budget=Math.min(10000,Math.min(machine.getEnergyStorageCapability(inputSide).getMaxReceive(),
                    machine.getEnergyStorageCapability(outputSide).getMaxExtract()))/2;
                require(budget>0 && input.receive(budget,false)==budget && input.getAmount()==budget,"MFSU sided EU input budget: "+spec.id());
                var stack=net.minecraft.core.registries.BuiltInRegistries.ITEM.get(SISlashBlade.id(spec.id())).getDefaultInstance();
                var blade=(ElectricBladeItem)stack.getItem();blade.setEnergy(stack,0);
                machine.setItem(0,stack);machine.setItem(1,ItemStack.EMPTY);
                AbstractEnergyStorageBlockEntity.tick(level,pos,level.getBlockState(pos),machine);
                var charged=machine.getItem(0);long received=blade.getEnergy(charged);
                require(received>0 && received<=spec.transfer(),"MFSU charge rate: "+spec.id());
                require(input.getAmount()+received==budget,"MFSU charge conservation: "+spec.id());
                long remainder=input.getAmount();
                require(output.extract(remainder,false)==remainder && input.getAmount()==0,"MFSU sided EU output: "+spec.id());
                machine.setItem(0,ItemStack.EMPTY);machine.setItem(1,charged);
                require(input.receive(1,true)==1,"MFSU discharge fixture exhausted its input budget: "+spec.id());
                AbstractEnergyStorageBlockEntity.tick(level,pos,level.getBlockState(pos),machine);
                require(input.getAmount()==0 && blade.getEnergy(charged)==received,"MFSU discharge slot extracted tool EU");
                machine.clearContent();
            } finally {
                if(level.getBlockEntity(pos) instanceof net.minecraft.world.Container container)container.clearContent();
                level.setBlockAndUpdate(pos,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            }
        }
    }
}
