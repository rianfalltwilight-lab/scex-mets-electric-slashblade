package org.scex.sislashblade.contracts;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.phys.Vec3;
import org.scex.sislashblade.SISlashBlade;
import org.scex.sislashblade.combat.LegacyDrive;
import org.scex.sislashblade.combat.ParticleSword;

/** Real wave hit -> kinetic SE child -> child hit after the launching blade leaves the main hand. */
final class SourceBladeCombatContracts {
    private static void check(boolean value,String message) {if(!value)throw new AssertionError(message);}
    private static void unchanged(ItemStack expected,ItemStack actual,String mode,String stage) {
        if(!ItemStack.matches(expected,actual))throw new AssertionError("kinetic changed replacement item: "+mode+" at "+stage
            +"; before="+expected.getComponentsPatch()+"; after="+actual.getComponentsPatch());
    }
    static void run(ServerLevel world,Map<String,Object> results) {
        var owner=new net.neoforged.neoforge.common.util.FakePlayer(world,
            new com.mojang.authlib.GameProfile(UUID.randomUUID(),"SISourceChild"));
        var target=EntityType.ZOMBIE.create(world);
        check(target!=null,"kinetic source target creation");
        var tracked=new ArrayList<Entity>();
        var observations=new LinkedHashMap<String,Object>();
        Vec3 origin=world.getSharedSpawnPos().getCenter().add(0,90,0);
        owner.setPos(origin);owner.setYRot(0);owner.setYHeadRot(0);owner.setXRot(0);
        owner.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);owner.experienceLevel=40;
        target.setNoAi(true);target.setNoGravity(true);target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        try {
            check(world.addFreshEntity(owner),"kinetic source owner registration");tracked.add(owner);
            target.setPos(origin.add(0,0,4));check(world.addFreshEntity(target),"kinetic source target registration");tracked.add(target);
            for(String mode:new String[]{"electric_replacement","empty_hand","ordinary_replacement"}) {
                var source=SISlashBlade.BLADES.get("kineticenergyblade_final").get().getDefaultInstance();
                source.set(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
                var state=BladeStateAccess.of(source).orElseThrow();
                state.setComboSeq(net.minecraft.resources.ResourceLocation.parse("slashblade:combo_a1"));
                state.setLastActionTime(world.getGameTime());
                owner.setItemSlot(EquipmentSlot.MAINHAND,source);owner.setItemSlot(EquipmentSlot.OFFHAND,ItemStack.EMPTY);
                target.setPos(origin.add(0,0,4));target.setHealth(target.getMaxHealth());target.removeAllEffects();target.setDeltaMovement(Vec3.ZERO);
                var wave=LegacyDrive.doSlash(owner,90,1,Vec3.ZERO,false,2,0);tracked.add(wave);wave.setPos(target.position());
                String sourceId=source.get(SISlashBlade.BLADE_ID.get());
                check(sourceId!=null && !sourceId.isEmpty(),"wave did not capture source blade ID");
                ItemStack replacement=switch(mode) {
                    case "electric_replacement" -> SISlashBlade.BLADES.get("trblade_first").get().getDefaultInstance();
                    case "ordinary_replacement" -> new ItemStack(Items.IRON_SWORD);
                    default -> ItemStack.EMPTY;
                };
                // Native rank accounting reads the held blade's combo on any damage and
                // lazily installs its default runtime component. Isolate projectile changes
                // from that ordinary held-item initialization, while comparing every component.
                BladeStateAccess.of(replacement).ifPresent(replacementState->replacementState.getComboSeq());
                var replacementBefore=replacement.copy();
                long replacementEnergy=replacement.getItem() instanceof org.scex.sislashblade.ElectricBladeItem item
                    ?item.getEnergy(replacement):-1;
                owner.setItemSlot(EquipmentSlot.OFFHAND,source);owner.setItemSlot(EquipmentSlot.MAINHAND,replacement);
                var before=new java.util.HashSet<UUID>();world.getAllEntities().forEach(entity->before.add(entity.getUUID()));
                wave.tick();
                unchanged(replacementBefore,replacement,mode,"parent wave hit");
                var children=new ArrayList<ParticleSword>();
                world.getAllEntities().forEach(entity->{if(entity instanceof ParticleSword sword && !before.contains(entity.getUUID()))children.add(sword);});
                tracked.addAll(children);
                check(children.size()==1,"real kinetic wave did not create exactly one child after switch: "+mode);
                var child=children.getFirst();var saved=new net.minecraft.nbt.CompoundTag();child.addAdditionalSaveData(saved);
                check(sourceId.equals(saved.getString("si_blade_id")),"kinetic child rebound to current main hand: "+mode);
                int beforeWear=source.getDamageValue();float health=target.getHealth();
                child.configure(target,0,6);child.setPos(target.getEyePosition());child.setDeltaMovement(0,0,0.2);
                child.tick();
                check(child.isRemoved() && target.getHealth()<health,"kinetic child did not settle its real hit: "+mode);
                check(source.getDamageValue()==beforeWear+2,"kinetic child direct/shatter wear did not stay on original blade: "+mode);
                unchanged(replacementBefore,replacement,mode,"child direct/shatter hit");
                if(replacement.getItem() instanceof org.scex.sislashblade.ElectricBladeItem item)
                    check(item.getEnergy(replacement)==replacementEnergy,"kinetic changed replacement EU: "+mode);
                observations.put(mode,Map.of("source_wear",source.getDamageValue(),"child_wear",source.getDamageValue()-beforeWear,
                    "health_lost",health-target.getHealth(),"replacement_unchanged",true,"replacement_eu_before",replacementEnergy,
                    "replacement_eu_after",replacement.getItem() instanceof org.scex.sislashblade.ElectricBladeItem item?item.getEnergy(replacement):-1));
            }
            results.put("kinetic_descendant_preserves_switched_source",observations);
        } finally {tracked.forEach(Entity::discard);}
    }
}
