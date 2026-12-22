package org.scex.sislashblade.acceptance;

import com.miophas.singularity_iteration.common.item.armor.mio_icif_items_armors;
import com.miophas.singularity_iteration.core.api.item.IBatteryItem;
import java.util.*;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.event.SlashBladeEvent;
import mods.flammpfeil.slashblade.registry.slashblade.SlashBladeDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.scex.sislashblade.*;
import org.scex.sislashblade.combat.*;

/** 只布置场景并观察自然服务器 tick；技能必须来自真实客户端的原生输入包。 */
final class InputScenario {
    static final String[][] ARTS={
        {"hyperblade_second","energy_level_transition","legacy_drive"},
        {"mrblade_final","high_energy_particle_flow","particle_sword"},
        {"kineticenergyblade_final","kinetic_impact","legacy_drive"},
        {"bloodrev_extra","blood_revolution","particle_sword"},
        {"craftrev_extra","craft_revolution","particle_sword"},
        {"fox_elf","spear","legacy_drive"},
        {"fox_faerie","slash_dimension","dimension_field"}};
    static final int CASES=16;
    // Blood's inherited tan(3*i) formation includes Y=215.186985 at caster Y=290.
    private static final int ARENA_MIN=64,ARENA_MAX=128,ARENA_FLOOR=200,ARENA_CEILING=318;
    static String kind(int index) {return index<14?(index<7?"powered":"empty"):index==14?"idle":"charging";}
    static String[] art(int index) {return ARTS[index<14?index%7:0];}
    static String marker(int index) {return "input:"+index+":"+kind(index);}
    private final boolean network;
    private final String sceneId=UUID.randomUUID().toString();
    private final List<Map<String,Object>> passed=new ArrayList<>();
    private final Map<String,Integer> spawned=new TreeMap<>();
    private final List<String> arts=new ArrayList<>();
    private final List<Long> tickNanos=new ArrayList<>();
    private final List<UUID> owned=new ArrayList<>();
    private ServerPlayer caster;
    private LivingEntity target;
    private ItemStack blade=ItemStack.EMPTY,armor=ItemStack.EMPTY;
    private int index=-1,ticks,waiting,maxUse,lastUse,heldTicks,releaseAt=-1,terminal=-1,dropCount;
    private boolean started,sawForward;
    private Vec3 startPosition=Vec3.ZERO,releasePosition=Vec3.ZERO;
    private int acceptedHits;
    private long energyBefore,chargeBefore,provided,minimumChargeTicks,preNanos,chargeEnergyBeforeRelease;
    private float healthBefore;
    private volatile boolean done;
    private volatile Throwable failure;
    private Map<String,Object> report=Map.of();
    private Map<String,Object> failureDetails=Map.of();
    InputScenario(boolean network) {
        this.network=network;
        NeoForge.EVENT_BUS.addListener(this::joined);
        NeoForge.EVENT_BUS.addListener(this::performed);
        NeoForge.EVENT_BUS.addListener(this::pre);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,false,
            (net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event)->{
                if(!done && event.getEntity()==target && index<7 && event.getAmount()>2)event.setAmount(2);
            });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post event)->{
            if(!done && event.getEntity()==target && event.getNewDamage()>0)acceptedHits++;
        });
    }
    boolean done(){return done;}
    Throwable failure(){return failure;}
    Map<String,Object> report(){return report;}
    private void pre(ServerTickEvent.Pre event) {
        preNanos=System.nanoTime();
        if(done || index!=15 || caster==null || !caster.isUsingItem() || caster.getTicksUsingItem()>55)return;
        if(!(armor.getItem() instanceof IBatteryItem battery))return;
        long before=battery.getEnergy(armor);
        battery.setEnergy(armor,before+101);provided+=battery.getEnergy(armor)-before;
    }
    private void joined(EntityJoinLevelEvent event) {
        if(done || index<0 || terminal>=0 || event.getLevel().isClientSide())return;
        var entity=event.getEntity();
        if(entity instanceof net.minecraft.world.entity.item.ItemEntity item && caster!=null && entity.distanceToSqr(caster)<64*64
                && item.getItem().is(mods.flammpfeil.slashblade.data.tag.SlashBladeItemTags.PROUD_SOULS))dropCount++;
        if(entity instanceof mods.flammpfeil.slashblade.entity.Projectile projectile && projectile.getOwner()==caster
                && (entity instanceof LegacyDrive || entity instanceof ParticleSword || entity instanceof BladeField || entity instanceof DimensionField)) {
            String type=net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath();
            spawned.merge(type,1,Integer::sum);owned.add(entity.getUUID());
        }
    }
    private void performed(SlashBladeEvent.PerformSlashArtEvent event) {
        if(!done && terminal<0 && event.getEntityLiving()==caster && !caster.level().isClientSide())
            arts.add(String.valueOf(event.getComboState())+"@"+event.getElapsed());
    }
    void tick(MinecraftServer server) {
        if(done)return;
        try {
            if(preNanos!=0)tickNanos.add(System.nanoTime()-preNanos);
            if(terminal>=0) {
                ++terminal;
                if(network) {
                    check(terminal<=400,"等待A/B读取done并写完验收结果后离线超时");
                    if(server.getPlayerList().getPlayerByName("SCEXProbeA")==null && server.getPlayerList().getPlayerByName("SCEXProbeB")==null)complete();
                } else if(terminal>=40)complete();
                return;
            }
            if(index<0) {
                caster=network?server.getPlayerList().getPlayerByName("SCEXProbeA"):
                    server.getPlayerList().getPlayers().stream().findFirst().orElse(null);
                var observer=network?server.getPlayerList().getPlayerByName("SCEXProbeB"):null;
                if(caster==null || network && observer==null) {check(++waiting<1800,"真实输入客户端没有进入世界");return;}
                var world=server.overworld();
                for(int x=4;x<=8;x++)for(int z=4;z<=8;z++)world.getChunk(x,z);
                // Keep missed accelerating waves inside the player's natural entity-ticking area.
                // This input scenario checks natural lifetime OR wall collision completion; the
                // isolated entity contracts separately check exact TTL behavior.
                var wall=Blocks.QUARTZ_BLOCK.defaultBlockState();
                for(int x=ARENA_MIN;x<=ARENA_MAX;x++)for(int z=ARENA_MIN;z<=ARENA_MAX;z++) {
                    world.setBlockAndUpdate(new BlockPos(x,ARENA_FLOOR,z),wall);
                    world.setBlockAndUpdate(new BlockPos(x,ARENA_CEILING,z),Blocks.GLASS.defaultBlockState());
                }
                for(int y=ARENA_FLOOR+1;y<ARENA_CEILING;y++)for(int side=ARENA_MIN;side<=ARENA_MAX;side++) {
                    world.setBlockAndUpdate(new BlockPos(ARENA_MIN,y,side),wall);
                    world.setBlockAndUpdate(new BlockPos(ARENA_MAX,y,side),wall);
                    world.setBlockAndUpdate(new BlockPos(side,y,ARENA_MIN),wall);
                    world.setBlockAndUpdate(new BlockPos(side,y,ARENA_MAX),wall);
                }
                if(observer!=null) {
                    observer.setGameMode(GameType.CREATIVE);observer.getAbilities().flying=true;observer.onUpdateAbilities();
                    observer.teleportTo(world,108,291,106,Set.of(),90,0);
                }
                index=0;setup(server);return;
            }
            check(server.getPlayerList().getPlayer(caster.getUUID())==caster,"施法者在完成前离线");
            ticks++;
            check(ticks<600,"阶段没有收到完整自然输入："+marker(index));
            check(caster.getMainHandItem()==blade && !blade.isEmpty(),"持用期间原刀丢失／替换");
            if(index==14) {if(ticks>=140)finishCase(server);return;}
            int use=caster.getTicksUsingItem();
            if(caster.isUsingItem()) {
                if(started)check(use>=lastUse,"服务端连续持用计时重置："+lastUse+"→"+use);
                started=true;heldTicks++;lastUse=use;maxUse=Math.max(maxUse,use);
                if(caster.getData(mods.flammpfeil.slashblade.capability.inputstate.CapabilityInputState.INPUT_STATE.get()).getCommands().contains(mods.flammpfeil.slashblade.util.InputCommand.FORWARD))sawForward=true;
                if(index==15 && use>=15 && use<=50) {
                    minimumChargeTicks++;
                    var battery=(IBatteryItem)armor.getItem();
                    chargeEnergyBeforeRelease=((ElectricBladeItem)blade.getItem()).getEnergy(blade);
                    check(((ElectricBladeItem)blade.getItem()).getEnergy(blade)+battery.getEnergy(armor)==chargeBefore+provided,
                        "真实盔甲供电未守恒：阶段内发生了额外修复／重复扣电");
                }
            } else if(started && releaseAt<0){releaseAt=ticks;releasePosition=caster.position();}
            if(releaseAt>=0 && ticks-releaseAt>=80)finishCase(server);
        } catch(Throwable error) {failure=error;failureDetails=diagnostics(server);error.printStackTrace();cleanup(server);complete();}
    }
    private void setup(MinecraftServer server) {
        cleanup(server);
        ticks=heldTicks=maxUse=lastUse=dropCount=acceptedHits=0;releaseAt=-1;started=sawForward=false;provided=minimumChargeTicks=0;
        spawned.clear();arts.clear();
        caster.stopUsingItem();caster.removeAllEffects();caster.setGameMode(GameType.SURVIVAL);
        caster.getAbilities().mayfly=true;caster.getAbilities().flying=true;caster.onUpdateAbilities();
        caster.setNoGravity(true);caster.setHealth(caster.getMaxHealth());caster.getFoodData().setFoodLevel(20);
        float pitch=switch(art(index)[1]){case "blood_revolution"->-20;case "craft_revolution"->20;default->0;};
        caster.teleportTo(server.overworld(),96,290,96,Set.of(),0,pitch);caster.setYHeadRot(0);caster.setYBodyRot(0);caster.setDeltaMovement(Vec3.ZERO);
        startPosition=releasePosition=caster.position();
        caster.experienceLevel=0;
        caster.getData(mods.flammpfeil.slashblade.capability.concentrationrank.CapabilityConcentrationRank.RANK_POINT.get()).setRawRankPoint(0);
        var definition=server.registryAccess().lookupOrThrow(SlashBladeDefinition.REGISTRY_KEY)
            .getOrThrow(ResourceKey.create(SlashBladeDefinition.REGISTRY_KEY,SISlashBlade.id("legacy/"+art(index)[0])));
        blade=definition.value().getBlade(server.registryAccess());
        // 保留 ENCHANTED 条件并消除 Unbreaking 概率；不更改默认 SA、SE 或攻击属性。
        blade.set(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
        blade.enchant(server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.POWER),1);
        var item=(ElectricBladeItem)blade.getItem();
        item.setEnergy(blade,index>=7 && index<14?0:index>=14?item.getMaxEnergy()/2:item.getMaxEnergy());
        blade.set(SISlashBlade.BLADE_ID.get(),marker(index)+":"+sceneId);
        var state=BladeStateAccess.of(blade).orElseThrow();state.setProudSoulCount(10000);
        state.setComboSeq(net.minecraft.resources.ResourceLocation.parse("slashblade:none"));state.setLastActionTime(server.overworld().getGameTime()-200);
        caster.getInventory().clearContent();caster.getInventory().selected=0;caster.getInventory().setItem(0,blade);
        armor=mio_icif_items_armors.ARMOR_ENERGYPACK.get().getDefaultInstance();((IBatteryItem)armor.getItem()).setEnergy(armor,0);
        caster.setItemSlot(EquipmentSlot.CHEST,index>=14?armor:ItemStack.EMPTY);
        if(index<14) {
            var zombie=EntityType.ZOMBIE.create(server.overworld());check(zombie!=null,"无法建立受击靶");
            zombie.setNoAi(true);zombie.setNoGravity(true);zombie.setPersistenceRequired();
            zombie.setItemSlot(EquipmentSlot.HEAD,new ItemStack(net.minecraft.world.item.Items.CARVED_PUMPKIN));
            zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);zombie.setHealth(zombie.getMaxHealth());
            check(zombie.getHealth()==1024,"标准1024生命靶夹具异常");
            zombie.setPos(caster.position().add(caster.getLookAngle().scale(20)));check(server.overworld().addFreshEntity(zombie),"受击靶没有进入真实世界");
            target=zombie;state.setTargetEntityId(target);healthBefore=target.getHealth();
        }
        energyBefore=item.getEnergy(blade);chargeBefore=energyBefore;
        caster.inventoryMenu.broadcastChanges();
    }
    private void finishCase(MinecraftServer server) {
        var item=(ElectricBladeItem)blade.getItem();long after=item.getEnergy(blade);
        if(index<14 || index==15)check(started && heldTicks>=20 && maxUse>=20 && releaseAt>=0,"没有完成实际蓄力和释放");
        if(index<7) {
            check(arts.stream().anyMatch(art->art.startsWith("si_slashblade:"+art(index)[1]+"@")),"自然释放未进入对应 SA："+arts);
            check(spawned.getOrDefault(art(index)[2],0)>0,"自然 SA 未生成对应实体："+spawned);
            check(after<energyBefore,"有电 SA 未实际消耗 EU");
            check(acceptedHits>0 && target.getHealth()<healthBefore,"有电 SA 没有经过真实伤害结算命中靶");
        } else if(index<14) {
            // 原生事件通知不等于施放成功；零电以实际效果、刀和资源为判据。
            check(after==0 && spawned.isEmpty() && dropCount==0,"零电产生了专属实体／掉魂／电量");
            check(target.isAlive() && target.getHealth()==healthBefore && target.getActiveEffects().isEmpty() && !target.isOnFire(),"零电伤害或控制了远端靶");
        } else if(index==14)check(after==energyBefore,"空闲窗口电量自行改变");
        else check(minimumChargeTicks>=30 && provided>0,"真实甲供电持续使用窗口不足");
        if(index<14 && art(index)[1].equals("craft_revolution"))check(sawForward && releasePosition.subtract(startPosition).horizontalDistance()>0.05,"工艺 SA 未完成自然前进中的释放");
        long alive=owned.stream().map(server.overworld()::getEntity).filter(Objects::nonNull).filter(entity->!entity.isRemoved()).count();
        if(index<14)check(alive==0,"技能实体在场地内自然寿命／碰撞结束后仍存活："+alive);
        var row=new LinkedHashMap<String,Object>();
        row.put("index",index);row.put("kind",kind(index));row.put("art",art(index)[1]);row.put("held_ticks",heldTicks);row.put("maximum_use_ticks",maxUse);
        row.put("energy_before",energyBefore);row.put("energy_after",after);row.put("spawned",new TreeMap<>(spawned));row.put("native_art_events",new ArrayList<>(arts));
        row.put("charge_budget_eu",provided);row.put("charge_conservation_ticks",minimumChargeTicks);row.put("remaining_skill_entities",alive);passed.add(row);
        row.put("accepted_target_hits",acceptedHits);row.put("fixture_hit_cap",index<7?2:0);
        row.put("caster_pitch",caster.getXRot());row.put("release_displacement",releasePosition.subtract(startPosition).length());row.put("forward_input_seen",sawForward);
        if(index==15)row.put("charge_energy_during_hold",chargeEnergyBeforeRelease);
        if(++index>=CASES) {
            cleanup(server);blade.set(SISlashBlade.BLADE_ID.get(),"input:done");caster.inventoryMenu.broadcastChanges();terminal=0;
        } else setup(server);
    }
    private void cleanup(MinecraftServer server) {
        for(UUID id:owned){var entity=server.overworld().getEntity(id);if(entity!=null)entity.discard();}owned.clear();
        if(target!=null){target.discard();target=null;}
    }
    private Map<String,Object> diagnostics(MinecraftServer server) {
        var result=new LinkedHashMap<String,Object>();var world=server.overworld();
        result.put("stage",index);result.put("stage_ticks",ticks);result.put("release_at",releaseAt);
        result.put("spawned",new TreeMap<>(spawned));result.put("accepted_target_hits",acceptedHits);
        if(target!=null)result.put("target",Map.of("alive",target.isAlive(),"health",target.getHealth(),"position",vector(target.position())));
        var remaining=new ArrayList<Map<String,Object>>();
        for(UUID id:owned) {
            var entity=world.getEntity(id);if(entity==null || entity.isRemoved())continue;
            var saved=new net.minecraft.nbt.CompoundTag();entity.saveWithoutId(saved);
            var entry=new LinkedHashMap<String,Object>();
            entry.put("uuid",id.toString());entry.put("type",net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
            entry.put("position",vector(entity.position()));entry.put("velocity",vector(entity.getDeltaMovement()));entry.put("tick_count",entity.tickCount);
            entry.put("loaded",world.isLoaded(entity.blockPosition()));entry.put("entity_ticking",world.isPositionEntityTicking(entity.blockPosition()));
            if(saved.contains("si_age"))entry.put("saved_age",saved.getInt("si_age"));
            if(saved.contains("si_delay"))entry.put("saved_launch_delay",saved.getInt("si_delay"));
            if(saved.contains("si_lifetime"))entry.put("saved_lifetime",saved.getInt("si_lifetime"));
            if(entity instanceof LegacyDrive drive)entry.put("lifetime",drive.getLifetime());
            remaining.add(entry);
        }
        result.put("remaining_entities",remaining);return result;
    }
    private static List<Double> vector(Vec3 value){return List.of(value.x,value.y,value.z);}
    private void complete() {
        var result=new LinkedHashMap<String,Object>();result.put("success",failure==null && passed.size()==CASES);
        result.put("scope","七 SA 有电/零电自然按键矩阵及真实甲供电连续持用；计时、实体与 EU 由服务器独立观察");
        result.put("stages",new ArrayList<>(passed));result.put("stage_count",passed.size());result.put("server_tick_ms",percentiles(tickNanos));
        result.put("arena",Map.of("min_xz",ARENA_MIN,"max_xz",ARENA_MAX,"floor_y",ARENA_FLOOR,"ceiling_y",ARENA_CEILING,
            "chunk_count",25,"completion","natural_lifetime_or_wall_collision","extra_chunk_tickets",0));
        if(failure!=null){result.put("failure",failure.toString());result.put("failure_diagnostics",failureDetails);}report=result;done=true;
    }
    static Map<String,Object> percentiles(List<Long> values) {
        if(values.isEmpty())return Map.of("samples",0);
        var sorted=new ArrayList<>(values);Collections.sort(sorted);
        return Map.of("samples",values.size(),"p50",sorted.get(sorted.size()/2)/1e6,"p95",sorted.get(Math.min(sorted.size()-1,(int)(sorted.size()*0.95)))/1e6,"max",sorted.getLast()/1e6);
    }
    static void check(boolean condition,String message){if(!condition)throw new IllegalStateException(message);}
}
