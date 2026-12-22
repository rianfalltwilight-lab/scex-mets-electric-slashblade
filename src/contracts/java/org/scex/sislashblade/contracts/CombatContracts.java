package org.scex.sislashblade.contracts;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.scex.sislashblade.SISlashBlade;
import org.scex.sislashblade.ElectricBladeItem;
import org.scex.sislashblade.combat.*;
import mods.flammpfeil.slashblade.registry.ComboStateRegistry;
import mods.flammpfeil.slashblade.registry.slashblade.SlashBladeDefinition;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;

/** Executes registered combo actions and moving entity ticks in an isolated server scene. */
final class CombatContracts {
    private static void check(boolean ok,String message) {if(!ok) throw new AssertionError(message);}
    static void run(ServerLevel world,java.util.Map<String,Object> results) {
        LivingEntity owner=new net.neoforged.neoforge.common.util.FakePlayer(world,new com.mojang.authlib.GameProfile(java.util.UUID.fromString("849c849b-2132-4704-b7aa-7a7dd2b52161"),"SCEXCombatTest")) { @Override public boolean canHarmPlayer(net.minecraft.world.entity.player.Player other) { return getTeam()==null || !getTeam().isAlliedTo(other.getTeam()) || getTeam().isAllowFriendlyFire(); } },target=EntityType.ZOMBIE.create(world),second=EntityType.ZOMBIE.create(world);
        var spawned=new ArrayList<Entity>();
        Vec3 origin=world.getSharedSpawnPos().getCenter().add(0,40,0);
        try {
            check(owner!=null && target!=null && second!=null,"combat entities");
            for(var entity:List.of(owner,target,second)) {entity.setPos(origin);check(world.addFreshEntity(entity),"combat entity registration");spawned.add(entity);}
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100000);second.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100000);
            var cases=List.of(new String[]{"hyperblade_second","energy_level_transition","1"},
                new String[]{"mrblade_final","high_energy_particle_flow","10"},new String[]{"kineticenergyblade_final","kinetic_impact","1"},
                new String[]{"bloodrev_extra","blood_revolution","35"},new String[]{"craftrev_extra","craft_revolution","8"},
                new String[]{"fox_elf","spear","25"},new String[]{"fox_faerie","slash_dimension","6"});
            var passed=new ArrayList<String>();
            for(var test:cases) {
                var stack=world.registryAccess().lookupOrThrow(SlashBladeDefinition.REGISTRY_KEY)
                    .getOrThrow(net.minecraft.resources.ResourceKey.create(SlashBladeDefinition.REGISTRY_KEY,SISlashBlade.id("legacy/"+test[0]))).value().getBlade(world.registryAccess());
                // Remove durability RNG for exact energy assertions; named definitions carry high Unbreaking.
                stack.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS,net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
                owner.setItemSlot(EquipmentSlot.MAINHAND,stack);owner.setPos(origin);owner.setYRot(0);owner.setXRot(0);owner.setDeltaMovement(Vec3.ZERO);
                target.setPos(origin.add(0,0,4));target.setHealth(target.getMaxHealth());target.invulnerableTime=0;
                second.setPos(origin.add(20,0,0));
                long before=((ElectricBladeItem)stack.getItem()).getEnergy(stack);
                var existing=new java.util.HashSet<java.util.UUID>();world.getAllEntities().forEach(e->existing.add(e.getUUID()));
                ComboStateRegistry.REGISTRY.get(SISlashBlade.id(test[1])).clickAction(owner);
                var created=new ArrayList<Entity>();world.getAllEntities().forEach(e->{if(!existing.contains(e.getUUID())) created.add(e);});
                spawned.addAll(created);
                check(created.size()==Integer.parseInt(test[2]),"combo spawn count "+test[1]+": "+created.size());
                check(((ElectricBladeItem)stack.getItem()).getEnergy(stack)<before,"combo energy missing "+test[1]);
                if(test[1].equals("spear")) {
                    check(created.stream().filter(e->e instanceof LegacyDrive).mapToDouble(e->Math.abs(e.getDeltaMovement().y)).max().orElse(0)>0.3,"spear waves lack vertical spread");
                    check(owner.getDeltaMovement().horizontalDistance()>6.9,"spear dash missing");
                }
                created.forEach(Entity::discard);owner.removeAllEffects();passed.add(test[1]);
            }
            var player=(net.minecraft.server.level.ServerPlayer)owner;
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            owner.getData(mods.flammpfeil.slashblade.capability.concentrationrank.CapabilityConcentrationRank.RANK_POINT.get()).setRawRankPoint(0);
            directEnergyBoundaries(world,player,target,second,origin,results);
            for(var test:List.of(new String[]{"hyperblade_second","energy_level_transition"},new String[]{"kineticenergyblade_final","kinetic_impact"})) {
                var stack=SISlashBlade.BLADES.get(test[0]).get().getDefaultInstance();
                stack.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS,net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
                var item=(ElectricBladeItem)stack.getItem();item.spend(stack,item.getEnergy(stack)-1);
                owner.setItemSlot(EquipmentSlot.MAINHAND,stack);
                var existing=new java.util.HashSet<java.util.UUID>();world.getAllEntities().forEach(e->existing.add(e.getUUID()));
                ComboStateRegistry.REGISTRY.get(SISlashBlade.id(test[1])).clickAction(owner);
                var created=new ArrayList<Entity>();world.getAllEntities().forEach(e->{if(!existing.contains(e.getUUID()))created.add(e);});spawned.addAll(created);
                check(created.size()==1 && created.getFirst() instanceof LegacyDrive,"last-energy skill cancelled: "+test[1]);
                check(!stack.isEmpty() && item.getEnergy(stack)==0 && BladeStateAccess.of(stack).orElseThrow().isBroken(),"last-energy skill boundary: "+test[1]);
                created.forEach(Entity::discard);
            }
            results.put("durability_arts_last_energy_strike",true);
            var kinetic=SISlashBlade.BLADES.get("kineticenergyblade_final").get().getDefaultInstance();
            var kineticItem=(ElectricBladeItem)kinetic.getItem();kineticItem.spend(kinetic,kineticItem.getMaxEnergy()/2);
            owner.setItemSlot(EquipmentSlot.MAINHAND,kinetic);
            var kineticRank=owner.getData(mods.flammpfeil.slashblade.capability.concentrationrank.CapabilityConcentrationRank.RANK_POINT.get());
            kineticRank.setRawRankPoint(kineticRank.getUnitCapacity()*4);kineticRank.setLastUpdte(world.getGameTime());
            long kineticBefore=kineticItem.getEnergy(kinetic);
            var previous=new java.util.HashSet<java.util.UUID>();world.getAllEntities().forEach(e->previous.add(e.getUUID()));
            ComboStateRegistry.REGISTRY.get(SISlashBlade.id("kinetic_impact")).clickAction(owner);
            check(kineticItem.getEnergy(kinetic)>kineticBefore && kineticRank.getRawRankPoint()==3,"kinetic repair and legacy raw rank reset");
            var kineticCreated=new ArrayList<Entity>();world.getAllEntities().forEach(e->{if(!previous.contains(e.getUUID()))kineticCreated.add(e);});spawned.addAll(kineticCreated);
            check(kineticCreated.size()==1 && kineticCreated.getFirst() instanceof BladeField,"kinetic high-rank controller");kineticCreated.forEach(Entity::discard);kineticRank.setRawRankPoint(0);
            results.put("kinetic_high_rank_repair_and_raw_point_reset",true);

            var effectsPassed=new ArrayList<String>();
            for(String bladeName:List.of("mrblade_final","kineticenergyblade_final","fox_faerie","bloodrev_extra","craftrev_extra")) {
                var stack=world.registryAccess().lookupOrThrow(SlashBladeDefinition.REGISTRY_KEY)
                    .getOrThrow(net.minecraft.resources.ResourceKey.create(SlashBladeDefinition.REGISTRY_KEY,SISlashBlade.id("legacy/"+bladeName))).value().getBlade(world.registryAccess());
                // Remove durability RNG for exact energy assertions; named definitions carry high Unbreaking.
                stack.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS,net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
                owner.setItemSlot(EquipmentSlot.MAINHAND,stack);owner.setPos(origin);target.setPos(origin.add(0,0,2));
                target.setHealth(target.getMaxHealth());target.removeAllEffects();owner.removeAllEffects();
                var state=BladeStateAccess.of(stack).orElseThrow();state.setComboSeq(net.minecraft.resources.ResourceLocation.parse("slashblade:combo_a1"));
                player.experienceLevel=0;long lowEnergy=((ElectricBladeItem)stack.getItem()).getEnergy(stack);float lowHealth=target.getHealth();
                if(bladeName.equals("bloodrev_extra") || bladeName.equals("craftrev_extra"))
                    lowLevelRandomBranches(player,target,stack,bladeName,results);
                else {
                    player.getRandom().setSeed(4096L);
                    postHit(player,target,stack);
                }
                check(((ElectricBladeItem)stack.getItem()).getEnergy(stack)==lowEnergy && target.getHealth()==lowHealth,"below-level SE damaged target or drained EU: "+bladeName);
                player.experienceLevel=40;
                var empty=stack.copy();((ElectricBladeItem)empty.getItem()).setEnergy(empty,0);
                owner.setItemSlot(EquipmentSlot.MAINHAND,empty);
                owner.removeAllEffects();target.removeAllEffects();
                target.setDeltaMovement(Vec3.ZERO);target.clearFire();owner.setHealth(owner.getMaxHealth());
                var beforeEmpty=new java.util.HashSet<java.util.UUID>();world.getAllEntities().forEach(e->beforeEmpty.add(e.getUUID()));
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new mods.flammpfeil.slashblade.event.SlashBladeEvent.HitEvent(
                    empty,BladeStateAccess.of(empty).orElseThrow(),target,owner));
                var afterEmpty=new java.util.HashSet<java.util.UUID>();world.getAllEntities().forEach(e->afterEmpty.add(e.getUUID()));
                check(((ElectricBladeItem)empty.getItem()).getEnergy(empty)==0 && target.getHealth()==lowHealth
                    && owner.getActiveEffects().isEmpty() && target.getActiveEffects().isEmpty()
                    && !target.isOnFire() && target.getDeltaMovement().equals(Vec3.ZERO) && beforeEmpty.equals(afterEmpty),
                    "zero-energy SE produced damage/effects/entities: "+bladeName);
                owner.setItemSlot(EquipmentSlot.MAINHAND,stack);
                var existing=new java.util.HashSet<java.util.UUID>();world.getAllEntities().forEach(e->existing.add(e.getUUID()));
                if(bladeName.equals("mrblade_final") || bladeName.equals("bloodrev_extra"))
                    effectiveRandomBranches(player,target,second,stack,bladeName,results);
                else postHit(player,target,stack);
                var created=new ArrayList<Entity>();world.getAllEntities().forEach(e->{if(!existing.contains(e.getUUID())) created.add(e);});spawned.addAll(created);
                switch(bladeName) {
                    case "mrblade_final" -> check(target.getHealth()<lowHealth && ((ElectricBladeItem)stack.getItem()).getEnergy(stack)<lowEnergy,"MR SE not applied");
                    case "kineticenergyblade_final" -> check(created.size()==1 && stack.getOrDefault(SISlashBlade.EFFECT_COOLDOWN.get(),0)==5,"kinetic SE sword/cooldown");
                    case "fox_faerie" -> check(target.hasEffect(net.minecraft.world.effect.MobEffects.WEAKNESS) && target.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS),"fox SE area debuffs");
                    case "bloodrev_extra" -> check(owner.hasEffect(net.minecraft.world.effect.MobEffects.ABSORPTION) && ((ElectricBladeItem)stack.getItem()).getEnergy(stack)<lowEnergy,"blood SE buffs/energy");
                    case "craftrev_extra" -> check(created.size()==1 && target.getHealth()<lowHealth && target.isOnFire(),"craft SE sword/health/fire");
                }
                if(bladeName.equals("craftrev_extra")) {
                    var child=(ParticleSword)created.getFirst();
                    state.setLastActionTime(world.getGameTime());
                    child.configure(target,0,6);child.setPos(target.getEyePosition());child.setDeltaMovement(0,0,0.2);
                    var beforeChild=new java.util.HashSet<java.util.UUID>();world.getAllEntities().forEach(e->beforeChild.add(e.getUUID()));
                    float beforeChildHealth=target.getHealth();
                    child.tick();
                    check(child.isRemoved() && target.getHealth()<beforeChildHealth,"craft SE child did not execute its real hit");
                    var descendants=new ArrayList<Entity>();world.getAllEntities().forEach(e->{if(!beforeChild.contains(e.getUUID()))descendants.add(e);});
                    spawned.addAll(descendants);
                    check(descendants.stream().noneMatch(e->e instanceof ParticleSword),"craft SE child recursively spawned another sword");
                    float settled=target.getHealth();child.tick();
                    check(target.getHealth()==settled,"removed craft child repeated its hit");
                    results.put("craft_se_child_lifecycle_has_no_recursive_swords",true);
                }
                created.forEach(Entity::discard);
                if(bladeName.equals("craftrev_extra") || bladeName.equals("bloodrev_extra")) {
                    stack.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS,net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
                    stack.set(SISlashBlade.EFFECT_COOLDOWN.get(),0);
                    var battery=(ElectricBladeItem)stack.getItem();battery.spend(stack,battery.getEnergy(stack)-1);
                    target.setHealth(target.getMaxHealth());target.removeAllEffects();owner.removeAllEffects();
                    var ids=new java.util.HashSet<java.util.UUID>();world.getAllEntities().forEach(e->ids.add(e.getUUID()));
                    net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new mods.flammpfeil.slashblade.event.SlashBladeEvent.HitEvent(stack,state,target,owner));
                    check(!stack.isEmpty() && battery.getEnergy(stack)==0 && owner.hasEffect(net.minecraft.world.effect.MobEffects.ABSORPTION),"last-energy SE cancelled: "+bladeName);
                    var extras=new ArrayList<Entity>();world.getAllEntities().forEach(e->{if(!ids.contains(e.getUUID()))extras.add(e);});spawned.addAll(extras);extras.forEach(Entity::discard);
                }
                effectsPassed.add(bladeName);
            }
            target.removeAllEffects();second.removeAllEffects();owner.removeAllEffects();
            results.put("player_special_effects_and_level_gates",effectsPassed);
            new LaunchBlade().capture(null);
            var sheathBlade=SISlashBlade.BLADES.get("trblade_first").get().getDefaultInstance();
            owner.setItemSlot(EquipmentSlot.MAINHAND,sheathBlade);owner.setPos(origin);owner.setYRot(0);owner.setXRot(0);owner.setOnGround(true);
            var sheathState=BladeStateAccess.of(sheathBlade).orElseThrow();sheathState.setComboSeq(SISlashBlade.id("legacy_saya1"));
            var rankState=owner.getData(mods.flammpfeil.slashblade.capability.concentrationrank.CapabilityConcentrationRank.RANK_POINT.get());rankState.setRawRankPoint(0);
            var input=owner.getData(mods.flammpfeil.slashblade.capability.inputstate.CapabilityInputState.INPUT_STATE.get());
            input.getCommands().clear();input.getCommands().add(mods.flammpfeil.slashblade.util.InputCommand.R_CLICK);
            var nextEvent=new mods.flammpfeil.slashblade.event.SlashBladeEvent.NextComboEvent(sheathBlade,sheathState,owner,net.minecraft.resources.ResourceLocation.parse("slashblade:combo_a1"));
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(nextEvent);
            var expectedRoute=LegacyPresence.active(owner)?net.minecraft.resources.ResourceLocation.parse("slashblade_legacy_compat:saya1"):SISlashBlade.id("legacy_saya1");
            check(nextEvent.getNextCombo().equals(expectedRoute),"right-click ground sheath combo route: "+nextEvent.getNextCombo());input.getCommands().clear();
            target.setPos(origin.add(0,0,2));target.getAttribute(Attributes.ARMOR).setBaseValue(0);target.setHealth(2);target.invulnerableTime=0;
            ComboStateRegistry.REGISTRY.get(SISlashBlade.id("legacy_saya1")).clickAction(owner);
            check(target.getHealth()==1 && target.isAlive(),"saya hit must leave one health");
            ComboStateRegistry.REGISTRY.get(SISlashBlade.id("legacy_saya2")).clickAction(owner);
            check(target.getHealth()==1 && target.isAlive(),"second saya hit killed one-health target");
            check(ComboStateRegistry.REGISTRY.get(SISlashBlade.id("legacy_saya1")).getNext(owner).equals(SISlashBlade.id("legacy_saya2")),"saya continuation");
            target.setHealth(target.getMaxHealth());target.setPos(origin.add(20,0,0));
            check(ComboStateRegistry.REGISTRY.get(SISlashBlade.id("legacy_saya1")).getTimeoutMS()==1000,"saya1 reset window");
            check(ComboStateRegistry.REGISTRY.get(SISlashBlade.id("legacy_saya2")).getTimeoutMS()==1000,"saya2 reset window");
            results.put("legacy_ground_saya_nonlethal",true);
            var perfectBlade=world.registryAccess().lookupOrThrow(SlashBladeDefinition.REGISTRY_KEY)
                .getOrThrow(net.minecraft.resources.ResourceKey.create(SlashBladeDefinition.REGISTRY_KEY,SISlashBlade.id("legacy/hyperblade_second"))).value().getBlade(world.registryAccess());
            owner.setItemSlot(EquipmentSlot.MAINHAND,perfectBlade);
            ComboStateRegistry.REGISTRY.get(SISlashBlade.id("legacy_battou")).clickAction(owner);
            check(perfectBlade.getDamageValue()==10,"perfect bewitched battou extra durability");
            results.put("legacy_battou_perfect_extra_cost",true);
            owner.setItemSlot(EquipmentSlot.OFFHAND,SISlashBlade.BLADES.get("trblade_first").get().getDefaultInstance());
            input.getCommands().add(mods.flammpfeil.slashblade.util.InputCommand.R_CLICK);
            var forceRoute=new mods.flammpfeil.slashblade.event.SlashBladeEvent.NextComboEvent(perfectBlade,BladeStateAccess.of(perfectBlade).orElseThrow(),owner,net.minecraft.resources.ResourceLocation.parse("slashblade:combo_a1"));
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(forceRoute);
            var expectedForce=LegacyPresence.active(owner)?net.minecraft.resources.ResourceLocation.parse("slashblade_legacy_compat:force1"):SISlashBlade.id("legacy_force1");
            check(forceRoute.getNextCombo().equals(expectedForce),"offhand blade force route: "+forceRoute.getNextCombo());input.getCommands().clear();
            for(int stage=1;stage<=6;stage++) {
                var state=BladeStateAccess.of(perfectBlade).orElseThrow();state.setComboSeq(SISlashBlade.id("legacy_force"+stage));
                target.setPos(origin.add(0,0,2));target.setHealth(stage==3 || stage==4?2:target.getMaxHealth());
                ComboStateRegistry.REGISTRY.get(state.getComboSeq()).clickAction(owner);
                if(stage==3 || stage==4)check(target.getHealth()>=1 && target.isAlive(),"Force sheath stage must not kill");
                if(stage<6)check(ComboStateRegistry.REGISTRY.get(state.getComboSeq()).getNext(owner).equals(SISlashBlade.id("legacy_force"+(stage+1))),"Force continuation");
            }
            owner.setItemSlot(EquipmentSlot.OFFHAND,ItemStack.EMPTY);target.setHealth(target.getMaxHealth());target.setPos(origin.add(20,0,0));
            results.put("legacy_offhand_force_chain",true);



            // A FakePlayer never ticks its initial spawn protection down. Use the real server player
            // damage path with a packet sink; this remains a server fixture, not a network login.
            var victim=new net.minecraft.server.level.ServerPlayer(world.getServer(),world,
                new com.mojang.authlib.GameProfile(java.util.UUID.fromString("24477e1e-e2a1-4413-bb8c-c2e4c8211c5f"),"SCEXPvpTest"),net.minecraft.server.level.ClientInformation.createDefault());
            victim.connection=player.connection;
            victim.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);victim.setPos(origin.add(30,0,0));
            world.addNewPlayer(victim);spawned.add(victim);
            for(int tick=0;tick<80;tick++)victim.tick();
            var transferred=SISlashBlade.BLADES.get("trblade_first").get().getDefaultInstance();
            owner.setItemSlot(EquipmentSlot.MAINHAND,transferred);
            var launch=new LaunchBlade();launch.capture(owner);
            var savedSource=new net.minecraft.nbt.CompoundTag();launch.save(savedSource);
            owner.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
            victim.getInventory().setItem(8,transferred);
            var restoredSource=new LaunchBlade();restoredSource.load(savedSource);
            check(restoredSource.resolve(owner)==transferred,"reloaded launch source transferred to another player");
            victim.getInventory().setItem(8,ItemStack.EMPTY);
            results.put("source_blade_transferred_player_inventory",true);
            var chestPos=net.minecraft.core.BlockPos.containing(origin.add(0,5,0));
            var oldBlock=world.getBlockState(chestPos);
            check(oldBlock.isAir(),"chest fixture needs an empty position");
            world.setBlockAndUpdate(chestPos,net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
            try {
                var chest=(net.minecraft.world.level.block.entity.ChestBlockEntity)world.getBlockEntity(chestPos);
                check(chest!=null,"chest creation");chest.setItem(0,transferred);
                var chestSource=new LaunchBlade();chestSource.load(savedSource);
                check(chestSource.resolve(owner)==chest.getItem(0),"reloaded source blade in loaded chest");
                long beforeChest=((ElectricBladeItem)transferred.getItem()).getEnergy(transferred);
                chestSource.hit(owner,target);
                check(((ElectricBladeItem)transferred.getItem()).getEnergy(transferred)<beforeChest,"chest source blade not charged");
                chest.clearContent();check(chestSource.resolve(owner).isEmpty(),"removed container source must not charge stale stack");results.put("source_blade_loaded_chest",true);
            } finally {world.setBlockAndUpdate(chestPos,oldBlock);}

            boolean serverPvp=world.getServer().isPvpAllowed();
            boolean bladePvp=mods.flammpfeil.slashblade.SlashBladeConfig.PVP_ENABLE.get();
            boolean friendly=mods.flammpfeil.slashblade.SlashBladeConfig.FRIENDLY_ENABLE.get();
            try {
                mods.flammpfeil.slashblade.SlashBladeConfig.PVP_ENABLE.set(true);
                mods.flammpfeil.slashblade.SlashBladeConfig.FRIENDLY_ENABLE.set(true);
                player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                owner.setItemSlot(EquipmentSlot.MAINHAND,SISlashBlade.BLADES.get("trblade_first").get().getDefaultInstance());
                owner.setPos(victim.position().add(0,0,-3));
                world.getServer().setPvpAllowed(false);
                check(!CombatTargets.eligible(owner,victim),"server PVP disabled must reject direct-health effects");
                float health=victim.getHealth();
                var blocked=LegacyDrive.doSlash(owner,90,40,Vec3.ZERO,false,2,0);blocked.setIsCritical(true);blocked.setPos(victim.position());spawned.add(blocked);blocked.tick();blocked.discard();
                check(victim.getHealth()==health,"PVP-off wave damaged player");
                world.getServer().setPvpAllowed(true);
                check(CombatTargets.eligible(owner,victim),"PVP enabled target rejected");
                var allowed=LegacyDrive.doSlash(owner,90,40,Vec3.ZERO,false,2,0);allowed.setIsCritical(true);allowed.setPos(victim.position());spawned.add(allowed);allowed.tick();allowed.discard();
                check(victim.getHealth()<health,"PVP-on wave did not damage player");
                mods.flammpfeil.slashblade.SlashBladeConfig.PVP_ENABLE.set(false);
                check(!CombatTargets.eligible(owner,victim),"SlashBlade PVP disabled must reject player");
                float protectedHealth=victim.getHealth();
                CombatTargets.extraDamage(owner,victim,10);
                check(victim.getHealth()==protectedHealth,"Direct extra damage bypassed SlashBlade PVP switch");
                results.put("pvp_server_and_slashblade_gates",true);
            } finally {
                world.getServer().setPvpAllowed(serverPvp);
                mods.flammpfeil.slashblade.SlashBladeConfig.PVP_ENABLE.set(bladePvp);
                mods.flammpfeil.slashblade.SlashBladeConfig.FRIENDLY_ENABLE.set(friendly);
                victim.discard();
            }

            // Every-tick area single hits and two-tick multi-hit cadence, with two simultaneous targets.
            var blade=SISlashBlade.BLADES.get("trblade_first").get().getDefaultInstance();owner.setItemSlot(EquipmentSlot.MAINHAND,blade);
            owner.setPos(origin.add(0,0,-10));target.setPos(origin);second.setPos(origin.add(0.5,0,0));
            target.setHealth(target.getMaxHealth());second.setHealth(second.getMaxHealth());
            var drive=LegacyDrive.doSlash(owner,90,40,Vec3.ZERO,false,2,0);drive.setPos(origin);spawned.add(drive);
            drive.tick();drive.tick();
            check(target.getHealth()==target.getMaxHealth()-2 && second.getHealth()==second.getMaxHealth()-2,"single wave must hit area targets once");
            drive.discard();
            var multi=LegacyDrive.doSlash(owner,90,40,Vec3.ZERO,true,2,0);multi.setPos(origin);spawned.add(multi);
            second.setPos(origin.add(20,0,0));
            multi.tick();check(target.getHealth()==target.getMaxHealth()-4 && second.getHealth()==second.getMaxHealth()-2,
                "multi first contact must hit immediately without hitting the distant target");
            second.setPos(origin.add(0.5,0,0));
            multi.tick();check(target.getHealth()==target.getMaxHealth()-4 && second.getHealth()==second.getMaxHealth()-4,
                "multi tick two must wait for first target but hit newly entering target");
            multi.tick();check(target.getHealth()==target.getMaxHealth()-6 && second.getHealth()==second.getMaxHealth()-4,
                "multi tick three must repeat first target after two ticks and wait for second");
            multi.tick();check(target.getHealth()==target.getMaxHealth()-6 && second.getHealth()==second.getMaxHealth()-6,
                "multi tick four must repeat only second target after two ticks");multi.discard();
            results.put("wave_per_target_two_tick_cadence_and_first_contact",true);
            var dragon=EntityType.ENDER_DRAGON.create(world);check(dragon!=null,"dragon fixture");
            dragon.setPos(origin.add(40,0,0));check(world.addFreshEntity(dragon),"dragon registration");spawned.add(dragon);
            for(var part:dragon.getSubEntities())part.setPos(origin.add(40,0,0));
            owner.setPos(origin.add(40,0,-8));
            float dragonHealth=dragon.getHealth();
            var multipartWave=LegacyDrive.doSlash(owner,90,40,Vec3.ZERO,false,8,0);multipartWave.setPos(origin.add(40,0,0));spawned.add(multipartWave);
            multipartWave.tick();multipartWave.discard();
            check(dragon.getHealth()<dragonHealth,"wave must damage actual dragon part");
            float afterWave=dragon.getHealth();
            var particle=new ParticleSword(RevolutionArts.SWORD.get(),world);particle.setOwner(owner);particle.setDamage(4);
            particle.configure(dragon.getSubEntities()[0],0,40);particle.setPos(origin.add(40,1,-4));particle.setDeltaMovement(0,0,8);
            check(world.addFreshEntity(particle),"multipart particle registration");spawned.add(particle);particle.tick();
            check(particle.isRemoved() && dragon.getHealth()<afterWave,"particle sword must hit actual dragon part: removed="+particle.isRemoved()+", health="+dragon.getHealth()+", before="+afterWave);dragon.discard();
            results.put("dragon_multipart_particle_damage",true);
            results.put("dragon_multipart_wave_damage",true);
            var moving=LegacyDrive.doSlash(owner,90,40,Vec3.ZERO,false,2,1);moving.setPos(origin.add(20,0,0));spawned.add(moving);
            double speed=moving.getDeltaMovement().length();moving.tick();check(Math.abs(moving.getDeltaMovement().length()-speed*1.05f)<1e-5,"legacy drive acceleration");
            var own=EntityType.SNOWBALL.create(world);var hostile=EntityType.SNOWBALL.create(world);
            check(own!=null && hostile!=null,"projectile creation");own.setOwner(owner);hostile.setOwner(target);
            own.setPos(origin);hostile.setPos(origin);world.addFreshEntity(own);world.addFreshEntity(hostile);spawned.add(own);spawned.add(hostile);
            LegacyProjectiles.clear(owner,new net.minecraft.world.phys.AABB(origin.add(-1,-1,-1),origin.add(1,1,1)),2,moving);
            check(!own.isRemoved() && hostile.isRemoved(),"projectile owner exclusion/destruction");
            var recovery=ComboStateRegistry.REGISTRY.get(SISlashBlade.id("legacy_dimension_recovery"));
            check(recovery!=null,"legacy recovery registration");
            var beforeRecovery=new java.util.HashSet<java.util.UUID>();world.getAllEntities().forEach(e->beforeRecovery.add(e.getUUID()));
            recovery.clickAction(owner);recovery.tickAction(owner);
            var afterRecovery=new java.util.HashSet<java.util.UUID>();world.getAllEntities().forEach(e->afterRecovery.add(e.getUUID()));
            check(beforeRecovery.equals(afterRecovery),"recovery spawned an extra native attack");
            check(recovery.getNextOfTimeout(owner).toString().equals("slashblade:judgement_cut_sheath"),"recovery did not sheath");
            results.put("recovery_without_duplicate_attack",true);
            results.put("registered_combo_actions",passed);results.put("wave_area_cadence_acceleration",true);results.put("hostile_projectile_interception",true);
        } finally {spawned.forEach(Entity::discard);}
        SourceBladeCombatContracts.run(world,results);
        CrowdCombatContracts.run(world,results);
    }

    /** 批准成本作为独立常数；调用注册 Combo，不复用生产 ArtCost 作为测试预期。 */
    private static void directEnergyBoundaries(ServerLevel world,net.minecraft.server.level.ServerPlayer owner,
            LivingEntity target,LivingEntity other,Vec3 origin,java.util.Map<String,Object> results) {
        record DirectArt(String blade,String combo,long cost,int swords,int drives,int controls,int dimensions) {}
        var cases=List.of(
            new DirectArt("mrblade_final","high_energy_particle_flow",1_000_000L,10,0,0,0),
            new DirectArt("bloodrev_extra","blood_revolution",1_000_000L,35,0,0,0),
            new DirectArt("craftrev_extra","craft_revolution",1_000_000L,7,0,1,0),
            new DirectArt("fox_elf","spear",10_000L,0,24,1,0),
            new DirectArt("fox_faerie","slash_dimension",10_000L,0,5,0,1));
        var observations=new ArrayList<java.util.Map<String,Object>>();
        var rank=owner.getData(mods.flammpfeil.slashblade.capability.concentrationrank.CapabilityConcentrationRank.RANK_POINT.get());
        for(var test:cases)for(boolean enough:List.of(false,true)) {
            var existing=new java.util.HashSet<java.util.UUID>();world.getAllEntities().forEach(entity->existing.add(entity.getUUID()));
            try {
                for(var entity:List.of(owner,target,other))resetBoundaryEntity(entity);
                rank.setRawRankPoint(0);rank.setLastUpdte(world.getGameTime());
                owner.setPos(origin);owner.setYRot(0);owner.setXRot(0);owner.setOnGround(true);
                target.setPos(origin.add(0,0,4));other.setPos(origin.add(20,0,0));
                var stack=world.registryAccess().lookupOrThrow(SlashBladeDefinition.REGISTRY_KEY)
                    .getOrThrow(net.minecraft.resources.ResourceKey.create(SlashBladeDefinition.REGISTRY_KEY,SISlashBlade.id("legacy/"+test.blade())))
                    .value().getBlade(world.registryAccess());
                stack.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS,net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
                var blade=(ElectricBladeItem)stack.getItem();var state=BladeStateAccess.of(stack).orElseThrow();
                state.setTargetEntityId(target);owner.setItemSlot(EquipmentSlot.MAINHAND,stack);
                long supplied=enough?test.cost():test.cost()-1;blade.setEnergy(stack,supplied);
                check(!state.isBroken() && !state.isSealed() && owner.isAlive() && target.isAlive(),"direct-cost fixture is not usable: "+test.combo());
                check(state.getTargetEntity(world)==target,"direct-cost fixture did not lock its live target");
                var unchanged=stack.save(world.registryAccess());
                float beforeHealth=target.getHealth(),beforeOther=other.getHealth(),beforeOwner=owner.getHealth();
                var targetControl=target.getData(mods.flammpfeil.slashblade.capability.mobeffect.CapabilityMobEffect.MOB_EFFECT.get());
                var ownerControl=owner.getData(mods.flammpfeil.slashblade.capability.mobeffect.CapabilityMobEffect.MOB_EFFECT.get());
                long beforeStun=targetControl.getStunTimeOut();var beforeUntouchable=ownerControl.getUntouchableTimeOut();
                owner.getRandom().setSeed(0L);
                ComboStateRegistry.REGISTRY.get(SISlashBlade.id(test.combo())).clickAction(owner);
                var created=new ArrayList<Entity>();world.getAllEntities().forEach(entity->{if(!existing.contains(entity.getUUID()))created.add(entity);});
                if(!enough) {
                    check(created.isEmpty() && blade.getEnergy(stack)==supplied && unchanged.equals(stack.save(world.registryAccess())),
                        "underfunded direct art generated entities or changed blade/EU: "+test.combo());
                    check(target.getHealth()==beforeHealth && other.getHealth()==beforeOther && owner.getHealth()==beforeOwner && target.isAlive()
                        && owner.getActiveEffects().isEmpty() && target.getActiveEffects().isEmpty() && other.getActiveEffects().isEmpty()
                        && owner.position().equals(origin) && target.position().equals(origin.add(0,0,4))
                        && owner.getDeltaMovement().equals(Vec3.ZERO) && target.getDeltaMovement().equals(Vec3.ZERO) && other.getDeltaMovement().equals(Vec3.ZERO)
                        && !owner.hasImpulse && !target.hasImpulse && targetControl.getStunTimeOut()==beforeStun
                        && ownerControl.getUntouchableTimeOut().equals(beforeUntouchable),
                        "underfunded direct art damaged, moved, stunned or buffed an entity: "+test.combo());
                } else {
                    check(created.size()==test.swords()+test.drives()+test.controls()+test.dimensions()
                        && created.stream().filter(entity->entity instanceof ParticleSword).count()==test.swords()
                        && created.stream().filter(entity->entity instanceof LegacyDrive).count()==test.drives()
                        && created.stream().filter(entity->entity instanceof BladeField).count()==test.controls()
                        && created.stream().filter(entity->entity instanceof DimensionField).count()==test.dimensions(),
                        "exact-cost direct art spawned the wrong entities: "+test.combo()+" / "+created.size());
                    check(!stack.isEmpty() && stack.getCount()==1 && blade.getEnergy(stack)==0 && state.isBroken(),
                        "exact-cost direct art lost blade or did not exhaust EU: "+test.combo());
                }
                observations.add(java.util.Map.of("art",test.combo(),"independent_cost_eu",test.cost(),"supplied_eu",supplied,
                    "enough",enough,"remaining_eu",blade.getEnergy(stack),"spawned",created.size(),"target_health_lost",beforeHealth-target.getHealth()));
            } finally {
                // Collect again even when an assertion failed before the normal collection point.
                var created=new ArrayList<Entity>();world.getAllEntities().forEach(entity->{if(!existing.contains(entity.getUUID()))created.add(entity);});
                created.forEach(Entity::discard);
                for(var entity:List.of(owner,target,other))resetBoundaryEntity(entity);
                rank.setRawRankPoint(0);rank.setLastUpdte(world.getGameTime());
                owner.setPos(origin);target.setPos(origin.add(0,0,4));other.setPos(origin.add(20,0,0));
            }
        }
        results.put("direct_eu_arts_cost_minus_one_and_exact_cost",observations);
    }

    private static void resetBoundaryEntity(LivingEntity entity) {
        entity.removeAllEffects();entity.setAbsorptionAmount(0);entity.clearFire();entity.setHealth(entity.getMaxHealth());
        entity.deathTime=0;entity.hurtTime=0;entity.invulnerableTime=0;entity.setDeltaMovement(Vec3.ZERO);entity.hasImpulse=false;
        mods.flammpfeil.slashblade.ability.StunManager.removeStun(entity);
        var control=entity.getData(mods.flammpfeil.slashblade.capability.mobeffect.CapabilityMobEffect.MOB_EFFECT.get());
        control.setUntouchableTimeOut(java.util.Optional.empty());control.setUntouchableWorked(false);
    }

    /** 两个固定分支各发一次 HitEvent；这里验证 SE 事件层，不代替真实攻击输入验收。 */
    private static void effectiveRandomBranches(net.minecraft.server.level.ServerPlayer player,LivingEntity target,
            LivingEntity nearby,ItemStack stack,String name,java.util.Map<String,Object> results) {
        var blade=(ElectricBladeItem)stack.getItem();
        var observations=new ArrayList<java.util.Map<String,Object>>();
        Vec3 oldNearbyPosition=nearby.position();
        try {
            nearby.setPos(target.position().add(1,0,0));
            for(boolean trigger:List.of(false,true)) {
                long seed=trigger?0L:4096L;
                // Independent RNG checks the branch fixture before seeding the actual player RNG.
                check(net.minecraft.util.RandomSource.create(seed).nextBoolean()==trigger,"fixed boolean seed no longer selects "+trigger);
                blade.setEnergy(stack,blade.getMaxEnergy());stack.set(SISlashBlade.EFFECT_COOLDOWN.get(),0);
                target.setHealth(target.getMaxHealth());target.removeAllEffects();target.setAbsorptionAmount(0);target.clearFire();target.invulnerableTime=0;
                nearby.setHealth(nearby.getMaxHealth());nearby.removeAllEffects();nearby.setAbsorptionAmount(0);nearby.clearFire();nearby.invulnerableTime=0;
                player.removeAllEffects();player.setAbsorptionAmount(0);
                long beforeEnergy=blade.getEnergy(stack);float beforeHealth=target.getHealth(),beforeNearby=nearby.getHealth();
                player.getRandom().setSeed(seed);
                postHit(player,target,stack);
                int wear=name.equals("mrblade_final")?(trigger?1:0):5;
                long expectedCost=((long)wear*blade.getMaxEnergy()+stack.getMaxDamage()-1L)/stack.getMaxDamage();
                long spent=beforeEnergy-blade.getEnergy(stack);
                check(spent==expectedCost,"fixed-seed SE exact EU cost: "+name+" / "+trigger+" / "+spent+" != "+expectedCost);
                if(trigger)check(target.getHealth()<beforeHealth,"triggered random SE did not damage real target: "+name);
                else check(target.getHealth()==beforeHealth,"non-triggered random SE damaged target: "+name);
                if(name.equals("bloodrev_extra")) {
                    check(trigger?nearby.getHealth()<beforeNearby:nearby.getHealth()==beforeNearby,
                        "blood random explosion area branch mismatch: "+trigger);
                    requireEffect(player,net.minecraft.world.effect.MobEffects.DAMAGE_BOOST,150,3,"blood strength");
                    requireEffect(player,net.minecraft.world.effect.MobEffects.ABSORPTION,100,3,"blood absorption");
                    check(stack.getOrDefault(SISlashBlade.EFFECT_COOLDOWN.get(),0)==(trigger?7:0),"blood branch cooldown mismatch");
                } else check(nearby.getHealth()==beforeNearby && player.getActiveEffects().isEmpty(),"MR random branch changed unrelated target/buffs");
                observations.add(java.util.Map.of("seed",seed,"triggered",trigger,"hit_events",1,"eu_spent",spent,
                    "target_health_lost",beforeHealth-target.getHealth(),"nearby_health_lost",beforeNearby-nearby.getHealth()));
            }
        } finally {nearby.setPos(oldNearbyPosition);nearby.removeAllEffects();nearby.clearFire();}
        results.put("random_se_"+name+"_fixed_boolean_branches",observations);
    }

    private static void lowLevelRandomBranches(net.minecraft.server.level.ServerPlayer player,LivingEntity target,
            ItemStack stack,String name,java.util.Map<String,Object> results) {
        var blade=(ElectricBladeItem)stack.getItem();
        var observations=new ArrayList<java.util.Map<String,Object>>();
        for(boolean buff:List.of(false,true)) {
            long seed=buff?0L:4096L;int expectedRoll=buff?2:0;
            check(net.minecraft.util.RandomSource.create(seed).nextInt(4)==expectedRoll,"fixed nextInt(4) seed no longer selects "+expectedRoll);
            player.removeAllEffects();long beforeEnergy=blade.getEnergy(stack);float beforeHealth=target.getHealth();
            player.getRandom().setSeed(seed);postHit(player,target,stack);
            check(blade.getEnergy(stack)==beforeEnergy && target.getHealth()==beforeHealth,"low-level random SE spent EU or damaged target: "+name);
            if(!buff)check(player.getActiveEffects().isEmpty(),"zero random roll added low-level buffs: "+name);
            else {
                requireEffect(player,net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED,name.equals("bloodrev_extra")?100:80,2,"low-level speed");
                if(name.equals("bloodrev_extra"))requireEffect(player,net.minecraft.world.effect.MobEffects.DAMAGE_BOOST,100,2,"low-level blood strength");
                check(player.getActiveEffects().size()==(name.equals("bloodrev_extra")?2:1),"low-level random branch added unexpected buffs: "+name);
            }
            observations.add(java.util.Map.of("seed",seed,"expected_next_int_4",expectedRoll,"buff_applied",buff,"hit_events",1,
                "eu_spent",beforeEnergy-blade.getEnergy(stack),"target_health_lost",beforeHealth-target.getHealth()));
        }
        results.put("random_se_"+name+"_low_level_fixed_branches",observations);
    }

    private static void postHit(LivingEntity owner,LivingEntity target,ItemStack stack) {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new mods.flammpfeil.slashblade.event.SlashBladeEvent.HitEvent(
            stack,BladeStateAccess.of(stack).orElseThrow(),target,owner));
    }

    private static void requireEffect(LivingEntity owner,net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect,
            int duration,int amplifier,String label) {
        var applied=owner.getEffect(effect);
        check(applied!=null && applied.getDuration()==duration && applied.getAmplifier()==amplifier,"wrong fixed SE buff: "+label);
    }
}
