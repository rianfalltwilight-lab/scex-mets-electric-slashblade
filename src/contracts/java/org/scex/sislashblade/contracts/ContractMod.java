package org.scex.sislashblade.contracts;

import com.google.gson.GsonBuilder;
import com.singularity_iteration.mio_icif.api.MioIcifAPI;
import com.singularity_iteration.mio_icif.api.capability.IMioIcifCapabilities;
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
        results.put("scope","registry, recipe presence, SI API accounting and serialized item state; not client acceptance");
        try {
            var access=server.registryAccess();
            var definitions=access.lookupOrThrow(SlashBladeDefinition.REGISTRY_KEY);
            for(BladeSpec spec:BladeSpec.ALL) {
                var key=ResourceKey.create(SlashBladeDefinition.REGISTRY_KEY,SISlashBlade.id("legacy/"+spec.id()));
                ItemStack stack=definitions.getOrThrow(key).value().getBlade(access);
                require(stack.getItem() instanceof ElectricBladeItem,"wrong item class: "+spec.id());
                var blade=(ElectricBladeItem)stack.getItem();
                var state=BladeStateAccess.of(stack).orElseThrow();
                require(state.getMaxDamage()==spec.durability(),"durability: "+spec.id());
                require(state.getBaseAttackModifier()==spec.attack(),"attack: "+spec.id());
                require(stack.isEnchanted(),"missing enchantments: "+spec.id());
                require(SlashArtsRegistry.REGISTRY.containsKey(state.getSlashArtsKey()),"unregistered SA: "+spec.id());
                for(var effect:state.getSpecialEffects()) require(SpecialEffectsRegistry.REGISTRY.containsKey(effect),"unregistered effect");
                if(org.scex.sislashblade.RecipeConfig.ENABLED.get()) {
                require(server.getRecipeManager().byKey(SISlashBlade.id(spec.id())).isPresent(),"recipe missing: "+spec.id());
                var recipe=(SlashBladeShapedRecipe)server.getRecipeManager().byKey(SISlashBlade.id(spec.id())).orElseThrow().value();
                var inputs=new ArrayList<ItemStack>();
                for(var ingredient:recipe.getIngredients()) inputs.add(ingredient.isEmpty()?ItemStack.EMPTY:ingredient.getItems()[0].copy());
                var grid=CraftingInput.of(recipe.getWidth(),recipe.getHeight(),inputs);
                require(recipe.matches(grid,server.overworld()),"recipe minimum input rejected: "+spec.id());
                int totalKills=0,totalSouls=0;
                for(int slot=0;slot<inputs.size();slot++) {
                    var ingredientState=BladeStateAccess.of(inputs.get(slot));
                    if(ingredientState.isEmpty()) continue;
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
                    totalKills+=kills+17;totalSouls+=souls+23;
                }
                var crafted=recipe.assemble(grid,access);
                require(crafted.getItem()==stack.getItem() && crafted.isEnchanted(),"wrong crafted blade/enchantments");
                var craftedState=BladeStateAccess.of(crafted).orElseThrow();
                require(craftedState.getKillCount()==state.getKillCount()+totalKills,"lost inherited kills");
                require(craftedState.getProudSoulCount()==state.getProudSoulCount()+totalSouls,"lost inherited souls");
                } else require(server.getRecipeManager().byKey(SISlashBlade.id(spec.id())).isEmpty(),"disabled recipe still loaded");
                var electric=stack.getCapability(IMioIcifCapabilities.ELECTRIC_ITEM);
                require(electric!=null,"electric capability missing");
                blade.setEnergy(stack,0);
                for(int i=0;i<100;i++) require(blade.addEnergy(stack,1)==1,"small packet loss");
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
            JointProtectionContracts.run(world,results);
            CombatContracts.run(world,results);
            testCharger(server);
            results.put("mfsu_block_entity_charge",true);
        } catch(Throwable error) {
            results.put("success",false);results.put("failure",error.toString());error.printStackTrace();
        } finally {
            results.put("passed_blades",passed);
            try {Files.writeString(Path.of("contract-results.json"),new GsonBuilder().setPrettyPrinting().create().toJson(results));}
            catch(Exception error) {error.printStackTrace();}
            server.execute(()->server.halt(false));
        }
    }
    private static void testSwordExpiry(net.minecraft.server.level.ServerLevel world,net.minecraft.world.entity.LivingEntity owner,
            net.minecraft.world.entity.LivingEntity target,java.util.Map<String,Object> results) {
        var blade=owner.getMainHandItem();
        var expiry=new org.scex.sislashblade.combat.ParticleSword(org.scex.sislashblade.combat.RevolutionArts.SWORD.get(),world);
        expiry.setOwner(owner);expiry.configure(target,1,1);expiry.setPos(target.position());
        var tag=new net.minecraft.nbt.CompoundTag();require(expiry.save(tag),"expiry sword save");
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
        require(target.getHealth()==health-1 && replacement.getDamageValue()==0,"missing source substituted another blade");
        results.put("particle_shatter_and_source_blade",true);
    }
    private static void require(boolean condition,String message) { if(!condition) throw new AssertionError(message); }
    private static void testCharger(net.minecraft.server.MinecraftServer server) {
        var level=server.overworld();
        var pos=level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,level.getSharedSpawnPos()).above(4);
        require(level.isEmptyBlock(pos),"charger test needs an empty position");
        var block=net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("mio_icif:wiring/block_mfsu"));
        require(block!=net.minecraft.world.level.block.Blocks.AIR,"MFSU registration missing");
        level.setBlockAndUpdate(pos,block.defaultBlockState());
        try {
            var machine=(com.singularity_iteration.mio_icif.Blocks.entity.mio_icif_Energy_Container)level.getBlockEntity(pos);
            require(machine!=null,"MFSU block entity missing");
            var storage=machine.getEnergyStorageCapability(null);
            for(var spec:BladeSpec.ALL) {
                var stack=net.minecraft.core.registries.BuiltInRegistries.ITEM.get(SISlashBlade.id(spec.id())).getDefaultInstance();
                var blade=(ElectricBladeItem)stack.getItem();blade.setEnergy(stack,0);
                machine.setItem(0,stack);machine.setItem(1,ItemStack.EMPTY);storage.setEnergy(10000);
                com.singularity_iteration.mio_icif.Blocks.entity.mio_icif_Energy_Container.tick(level,pos,level.getBlockState(pos),machine);
                long received=blade.getEnergy(machine.getItem(0));
                require(received>0 && received<=spec.transfer(),"MFSU charge rate: "+spec.id());
                require(storage.getAmount()+received==10000,"MFSU charge conservation: "+spec.id());
                machine.setItem(0,ItemStack.EMPTY);machine.setItem(1,stack);storage.setEnergy(0);
                com.singularity_iteration.mio_icif.Blocks.entity.mio_icif_Energy_Container.tick(level,pos,level.getBlockState(pos),machine);
                require(storage.getAmount()==0 && blade.getEnergy(stack)==received,"MFSU discharge slot extracted tool EU");
            }
            machine.clearContent();
        } finally {level.setBlockAndUpdate(pos,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());}
    }
}
