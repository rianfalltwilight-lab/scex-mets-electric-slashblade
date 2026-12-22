package org.scex.sislashblade.acceptance;

import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.util.*;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.scex.sislashblade.*;
import org.scex.sislashblade.combat.*;
import org.scex.sislashblade.validation.RunEvidence;

/** 使用 vanilla keyUse 状态走完整输入管线；不调用 use/releaseUsing/SA 回调。 */
final class InputClientAcceptance {
    private final boolean network=Boolean.getBoolean("scex.acceptance.network");
    private final InputScenario serverScenario=network?null:new InputScenario(false);
    private final RecipeReloadAcceptance recipeReload=network?null:new RecipeReloadAcceptance();
    private final ViewerAcceptance viewer=network?null:new ViewerAcceptance();
    private final List<Map<String,Object>> passed=new ArrayList<>();
    private final List<Long> frames=new ArrayList<>();
    private final Set<Integer> seenEntities=new HashSet<>();
    private final Set<String> seenTypes=new TreeSet<>();
    private final Map<Integer,net.minecraft.world.phys.Vec3> previousPositions=new HashMap<>();
    private final Map<Integer,Integer> motionSamples=new HashMap<>();
    private record RenderSample(int tick,float partial,net.minecraft.world.phys.Vec3 position) {}
    private final Map<Integer,RenderSample> previousRendered=new HashMap<>();
    private final Map<Integer,Set<Integer>> renderedMovingTicks=new HashMap<>();
    private final Deque<Map<String,Object>> axisSamples=new ArrayDeque<>();
    private Map<String,Object> interpolationRegression=Map.of();
    private final List<String> screenshots=new ArrayList<>();
    private RunEvidence evidence;
    private PacketProbe packets;
    private Map<String,Long> before=Map.of(),windowBefore=Map.of(),windowAfter=Map.of();
    private int stage=-1,elapsed,waiting,useTicks,lastUse,maximumUse,windowSamples,renderSamples,actorEntityId=-1;
    private float maximumEquip;
    private double minimumAxisDot=1;
    private double minimumLatestVelocityDot=1;
    private boolean actor,done,connected,pressed,released,screenshotRequested,viewing;
    private String pendingScreenshot,writingScreenshot;
    private long lastFrame;
    InputClientAcceptance() {
        if(serverScenario!=null)NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event)->serverScenario.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,true,this::hand);
    }
    private void hand(RenderHandEvent event) {
        if(!done && actor && stage==15 && event.getHand()==InteractionHand.MAIN_HAND
                && useTicks>=20 && useTicks<=50) {
            renderSamples++;maximumEquip=Math.max(maximumEquip,event.getEquipProgress());
        }
    }
    void frame(Minecraft mc) {
        if(done)return;
        if(viewing && viewer!=null)viewer.frame(mc);
        long now=System.nanoTime();if(lastFrame!=0 && stage>=0)frames.add(now-lastFrame);lastFrame=now;
        try {sampleRenderedSwords(mc);} catch(Throwable error){finish(mc,error);return;}
        if(pendingScreenshot==null)return;
        String name=pendingScreenshot;pendingScreenshot=null;writingScreenshot=name;
        var path=mc.gameDirectory.toPath().resolve("screenshots").resolve(name);
        try {
            Files.deleteIfExists(path);
            Screenshot.grab(mc.gameDirectory,name,mc.getMainRenderTarget(),message->mc.execute(()->{
                if(done)return;
                try {InputScenario.check(Files.isRegularFile(path) && Files.size(path)>8,"输入验收截图没有落盘："+message.getString());screenshots.add(name);writingScreenshot=null;}
                catch(Throwable error){finish(mc,error);}
            }));
        } catch(Throwable error){finish(mc,error);}
    }
    void tick(Minecraft mc) {
        if(done)return;
        try {
            if(evidence==null)evidence=RunEvidence.begin(mc.gameDirectory.toPath(),network?"network-client":"input");
            if(mc.player==null || mc.level==null) {
                if(connected)throw new IllegalStateException("未收到全部自然输入阶段即断线："+passed.size());
                InputScenario.check(++waiting<2400,"客户端未进入输入验收世界");return;
            }
            if(viewing) {tickViewer(mc);return;}
            if(mc.screen!=null || mc.getOverlay()!=null)return;
            connected=true;mc.options.pauseOnLostFocus=false;
            actor=!network || mc.player.getGameProfile().getName().equals("SCEXProbeA");
            if(packets==null)packets=new PacketProbe(mc.getConnection().getConnection());
            if(!packets.ready())return;
            if(serverScenario!=null && serverScenario.done() && serverScenario.failure()!=null)throw new IllegalStateException("集成服务器输入验收失败",serverScenario.failure());
            Player source=actor?mc.player:mc.level.players().stream().filter(player->player.getGameProfile().getName().equals("SCEXProbeA")).findFirst().orElse(null);
            if(source==null){InputScenario.check(++waiting<2400,"观察者未收到真实施法者");return;}
            String marker=source.getMainHandItem().getOrDefault(SISlashBlade.BLADE_ID.get(),"");
            if(marker.equals("input:done")) {
                if(stage>=0)finishStage();stage=-1;
                InputScenario.check(passed.size()==InputScenario.CASES,"阶段数不足："+passed.size());
                if(writingScreenshot!=null || pendingScreenshot!=null)return;
                if(serverScenario!=null && !serverScenario.done())return;
                if(recipeReload!=null) {
                    recipeReload.tick(mc);if(!recipeReload.done())return;
                    if(recipeReload.failure()!=null)throw new IllegalStateException("真实配方重载/提示验收失败",recipeReload.failure());
                }
                if(viewer!=null){viewing=true;tickViewer(mc);return;}
                finish(mc,null);return;
            }
            if(!marker.startsWith("input:")){InputScenario.check(++waiting<2400,"未收到服务器阶段标记");return;}
            int incoming=Integer.parseInt(marker.split(":")[1]);
            if(incoming!=stage) {
                if(stage>=0)finishStage();
                InputScenario.check(incoming==passed.size(),"跳过输入阶段："+incoming+" / "+passed.size());
                stage=incoming;elapsed=useTicks=lastUse=maximumUse=windowSamples=renderSamples=0;maximumEquip=0;actorEntityId=source.getId();
                pressed=released=screenshotRequested=false;seenEntities.clear();seenTypes.clear();frames.clear();
                previousPositions.clear();motionSamples.clear();previousRendered.clear();renderedMovingTicks.clear();axisSamples.clear();minimumAxisDot=minimumLatestVelocityDot=1;
                if(interpolationRegression.isEmpty())interpolationRegression=interpolationRegression(mc);
                windowBefore=windowAfter=Map.of();packets.observe(marker,source.getId());before=packets.snapshot();
                mc.options.keyUse.setDown(false);mc.options.keyAttack.setDown(false);mc.options.keyUp.setDown(false);
                mc.setCameraEntity(mc.player);mc.options.setCameraType(actor && stage<14?CameraType.THIRD_PERSON_BACK:CameraType.FIRST_PERSON);
            }
            elapsed++;InputScenario.check(elapsed<700,"客户端阶段超时："+marker);
            if(actor) {
                if(stage!=14 && elapsed>=20 && !released) {
                    pressed=true;mc.options.keyUse.setDown(true);
                    if(mc.player.isUsingItem()) {
                        useTicks=mc.player.getTicksUsingItem();
                        InputScenario.check(useTicks>=lastUse,"客户端持用计时重置："+lastUse+"→"+useTicks);
                        lastUse=useTicks;maximumUse=Math.max(maximumUse,useTicks);
                        if(stage<14 && InputScenario.art(stage)[1].equals("craft_revolution") && useTicks>=70)mc.options.keyUp.setDown(true);
                        if(useTicks>=80) {mc.options.keyUse.setDown(false);mc.options.keyUp.setDown(false);released=true;}
                    } else if(lastUse>0)throw new IllegalStateException("按键保持期间客户端使用被中断");
                }
            } else mc.options.keyUse.setDown(false);
            boolean sample=stage==14 && elapsed>=30 && elapsed<=90
                || stage==15 && (actor?useTicks>=15 && useTicks<=50:elapsed>=35 && elapsed<=70);
            if(sample){if(windowSamples++==0)windowBefore=packets.snapshot();windowAfter=packets.snapshot();}
            for(var entity:mc.level.entitiesForRendering()) {
                if(!(entity instanceof mods.flammpfeil.slashblade.entity.Projectile projectile) || projectile.getOwner()==null || projectile.getOwner().getId()!=source.getId())continue;
                if(!(entity instanceof LegacyDrive || entity instanceof ParticleSword || entity instanceof BladeField || entity instanceof DimensionField))continue;
                seenEntities.add(entity.getId());seenTypes.add(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath());
                if(entity instanceof ParticleSword sword) {
                    var previous=previousPositions.put(entity.getId(),entity.position());
                    var velocity=sword.getDeltaMovement();
                    if(previous!=null && previous.distanceToSqr(entity.position())>1e-6 && velocity.lengthSqr()>1e-6) {
                        InputScenario.check(mc.getEntityRenderDispatcher().getRenderer(sword) instanceof mods.flammpfeil.slashblade.client.renderer.entity.SummonedSwordRenderer<?>,"真实 SA 幻影剑渲染器错误");
                        motionSamples.merge(entity.getId(),1,Integer::sum);
                    }
                }
                if(stage<7 && !screenshotRequested && (!(entity instanceof ParticleSword) || motionSamples.getOrDefault(entity.getId(),0)>=3)) {
                    screenshotRequested=true;pendingScreenshot=String.format("input-%02d-%s-%s.png",stage,InputScenario.art(stage)[1],actor?"actor":"observer");
                }
            }
        } catch(Throwable error){finish(mc,error);}
    }
    private void tickViewer(Minecraft mc) {
        viewer.tick(mc);if(!viewer.done())return;
        if(viewer.failure()!=null)throw new IllegalStateException("实际配方查看器页面验收失败",viewer.failure());
        finish(mc,null);
    }
    private void finishStage() {
        var counts=PacketProbe.difference(packets.snapshot(),before);
        var window=PacketProbe.difference(windowAfter,windowBefore);
        if(stage!=14 && actor) {
            InputScenario.check(pressed && released && maximumUse>=80,"客户端未完成自然按键蓄力释放");
            InputScenario.check(counts.getOrDefault("out.ServerboundUseItemPacket",0L)>0 && counts.getOrDefault("out.release_use",0L)>0,"没有真实 UseItem/Release 网络包");
            InputScenario.check(counts.keySet().stream().anyMatch(key->key.startsWith("out.payload.slashblade:")),"没有 SlashBlade 原生输入同步包");
        }
        if(stage<7) {
            InputScenario.check(seenTypes.contains(InputScenario.art(stage)[2]),"客户端未收到该技能实体及真实主人："+seenTypes);
            InputScenario.check(screenshotRequested,"没有采集输入施放画面");
            if(InputScenario.art(stage)[2].equals("particle_sword")) {
                InputScenario.check(motionSamples.values().stream().mapToInt(Integer::intValue).max().orElse(0)>=3,"真实 SA 幻影剑连续轨迹样本不足");
                InputScenario.check(renderedMovingTicks.entrySet().stream().anyMatch(entry->entry.getValue().size()>=3 && motionSamples.getOrDefault(entry.getKey(),0)>=3),
                    "真实 SA 幻影剑同一实体的 tick／渲染轨迹不足三个独立移动 tick");
            }
        } else if(stage<14)InputScenario.check(seenEntities.isEmpty(),"零电客户端收到专属技能实体");
        if(stage==14) {
            InputScenario.check(windowSamples>=50,"空闲网络采样不足");
            InputScenario.check(window.getOrDefault("held.slot",0L)+window.getOrDefault("held.content",0L)+window.getOrDefault("held.equipment",0L)==0,"无状态变化时仍同步持刀槽位："+window);
        }
        if(stage==15) {
            InputScenario.check(windowSamples>=30,"充电网络采样不足");
            long updates=window.getOrDefault("held.slot",0L)+window.getOrDefault("held.content",0L)+window.getOrDefault("held.equipment",0L);
            InputScenario.check(updates>0 && updates<=windowSamples*2L+4,"充电同步缺失或每 tick 重复发送："+window);
            InputScenario.check(window.getOrDefault("held.identical",0L)==0,"相同持刀内容被重复发包："+window);
            if(actor)InputScenario.check(renderSamples>0 && maximumEquip<0.2f,"充电发生重拿动画或没有实际手部渲染样本："+maximumEquip+" / "+renderSamples);
        }
        InputScenario.check(!frames.isEmpty(),"阶段无真实渲染帧");
        var row=new LinkedHashMap<String,Object>();row.put("index",stage);row.put("kind",InputScenario.kind(stage));row.put("art",InputScenario.art(stage)[1]);
        row.put("packets",counts);row.put("measured_window_packets",window);row.put("window_samples",windowSamples);row.put("maximum_use_ticks",maximumUse);
        row.put("observed_owned_entities",seenEntities.size());row.put("observed_types",new TreeSet<>(seenTypes));row.put("frame_ms",InputScenario.percentiles(frames));
        row.put("hand_render_samples",renderSamples);row.put("maximum_equip_progress",maximumEquip);passed.add(row);
        row.put("particle_moving_samples",new TreeMap<>(motionSamples));row.put("minimum_particle_axis_dot",minimumAxisDot);
        row.put("rendered_particle_moving_ticks",renderedTickCounts());row.put("minimum_axis_latest_velocity_dot",minimumLatestVelocityDot);
        row.put("particle_axis_samples",new ArrayList<>(axisSamples));
    }
    private static net.minecraft.world.phys.Vec3 modelAxis(float yawDegrees,float pitchDegrees) {
        double yaw=Math.toRadians(yawDegrees),pitch=Math.toRadians(pitchDegrees);
        return new net.minecraft.world.phys.Vec3(Math.sin(yaw)*Math.cos(pitch),Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch));
    }
    private static List<Double> vector(net.minecraft.world.phys.Vec3 value){return List.of(value.x,value.y,value.z);}
    private Map<Integer,Integer> renderedTickCounts() {
        var counts=new TreeMap<Integer,Integer>();renderedMovingTicks.forEach((id,ticks)->counts.put(id,ticks.size()));return counts;
    }
    private void sampleRenderedSwords(Minecraft mc) {
        if(stage<0 || stage>=14 || mc.level==null)return;
        for(var entity:mc.level.entitiesForRendering()) {
            if(!(entity instanceof ParticleSword sword) || sword.getOwner()==null || sword.getOwner().getId()!=actorEntityId)continue;
            float partial=mc.getTimer().getGameTimeDeltaPartialTick(!mc.level.tickRateManager().isEntityFrozen(sword));
            // Match LevelRenderer's xOld fields and SummonedSwordRenderer's rotLerp exactly.
            var position=new net.minecraft.world.phys.Vec3(net.minecraft.util.Mth.lerp(partial,sword.xOld,sword.getX()),
                net.minecraft.util.Mth.lerp(partial,sword.yOld,sword.getY()),net.minecraft.util.Mth.lerp(partial,sword.zOld,sword.getZ()));
            var current=new RenderSample(sword.tickCount,partial,position);
            var previous=previousRendered.put(sword.getId(),current);if(previous==null)continue;
            var movement=position.subtract(previous.position());if(movement.lengthSqr()<=1e-6)continue;
            float yaw=net.minecraft.util.Mth.rotLerp(partial,sword.yRotO,sword.getYRot());
            float pitch=net.minecraft.util.Mth.rotLerp(partial,sword.xRotO,sword.getXRot());
            var axis=modelAxis(yaw,pitch);var velocity=sword.getDeltaMovement();
            double movementDot=axis.dot(movement.normalize());
            boolean sameTick=previous.tick()==current.tick() && partial>previous.partial();
            var sample=new LinkedHashMap<String,Object>();sample.put("entity",sword.getId());sample.put("tick",current.tick());
            sample.put("previous_tick",previous.tick());sample.put("partial",partial);sample.put("previous_partial",previous.partial());
            sample.put("position",vector(position));sample.put("previous_position",vector(previous.position()));sample.put("movement",vector(movement));
            sample.put("velocity",vector(velocity));sample.put("yaw",yaw);sample.put("pitch",pitch);sample.put("axis",vector(axis));
            sample.put("axis_movement_dot",movementDot);sample.put("same_tick_asserted",sameTick);
            if(velocity.lengthSqr()>1e-6) {
                double latestDot=axis.dot(velocity.normalize());minimumLatestVelocityDot=Math.min(minimumLatestVelocityDot,latestDot);
                sample.put("axis_latest_velocity_dot",latestDot);
            }
            axisSamples.addLast(sample);if(axisSamples.size()>64)axisSamples.removeFirst();
            if(sameTick) {
                minimumAxisDot=Math.min(minimumAxisDot,movementDot);
                InputScenario.check(movementDot>=0.98,"真实 SA 幻影剑刀轴偏离同 tick 渲染位移："+movementDot+" entity="+sword.getId());
                renderedMovingTicks.computeIfAbsent(sword.getId(),ignored->new HashSet<>()).add(sword.tickCount);
            }
        }
    }
    private static Map<String,Object> interpolationRegression(Minecraft mc) {
        var sword=new ParticleSword(RevolutionArts.SWORD.get(),mc.level);
        var direction=new net.minecraft.world.phys.Vec3(0.5,0,Math.sqrt(3)/2);var destination=direction.scale(3);
        sword.setPos(0,0,0);sword.setYRot(0);sword.setXRot(0);
        sword.lerpMotion(direction.x*1.75,direction.y*1.75,direction.z*1.75);
        sword.lerpTo(destination.x,destination.y,destination.z,30,0,3);
        double minimum=1;
        for(int step=1;step<=3;step++) {
            var previous=sword.position();sword.tick();var movement=sword.position().subtract(previous);
            InputScenario.check(sword.position().distanceToSqr(direction.scale(step))<1e-12,"三步客户端插值位置错误："+step);
            double dot=modelAxis(sword.getYRot(),sword.getXRot()).dot(movement.normalize());minimum=Math.min(minimum,dot);
            InputScenario.check(dot>=0.98,"客户端三步转向插值刀轴未跟随真实位移："+dot);
            InputScenario.check(Math.abs(sword.yRotO-sword.getYRot())<1e-5 && Math.abs(sword.xRotO-sword.getXRot())<1e-5,
                "原生 renderer 会再次从旧角度插值，造成移动中的刀轴滞后");
        }
        sword.discard();
        return Map.of("success",true,"steps",3,"target_yaw",30,"minimum_axis_movement_dot",minimum,
            "old_independent_angle_interpolation_first_step_dot",Math.cos(Math.toRadians(20)),"registered_in_world",false);
    }
    private void finish(Minecraft mc,Throwable error) {
        if(done)return;done=true;mc.options.keyUse.setDown(false);mc.options.keyAttack.setDown(false);mc.options.keyUp.setDown(false);mc.setCameraEntity(mc.player);mc.options.setCameraType(CameraType.FIRST_PERSON);
        if(packets!=null)packets.close();
        var result=new LinkedHashMap<String,Object>();boolean success=error==null && passed.size()==InputScenario.CASES && screenshots.size()==7;
        result.put("success",success);result.put("role",actor?"actor":"observer");result.put("stage_count",passed.size());result.put("stages",passed);result.put("screenshots",screenshots);
        result.put("client_interpolation_regression",interpolationRegression);
        if(error!=null)result.put("active_stage_diagnostics",Map.of("stage",stage,"elapsed",elapsed,"particle_moving_ticks",new TreeMap<>(motionSamples),
            "rendered_particle_moving_ticks",renderedTickCounts(),"minimum_axis_movement_dot",minimumAxisDot,
            "minimum_axis_latest_velocity_dot",minimumLatestVelocityDot,"particle_axis_samples",new ArrayList<>(axisSamples)));
        result.put("scope","程序驱动 vanilla keyUse，经过真实原生包与服务器释放；七 SA 有电/零电，空闲与真实甲充电槽位包、持用及渲染采样；不代表物理键盘驱动或全部游戏场景");
        if(serverScenario!=null){result.put("server",serverScenario.report());if(!Boolean.TRUE.equals(serverScenario.report().get("success")))result.put("success",false);}
        if(recipeReload!=null){result.put("recipe_reload",recipeReload.report());if(!Boolean.TRUE.equals(recipeReload.report().get("success")))result.put("success",false);}
        if(viewer!=null){result.put("viewer",viewer.report());if(!Boolean.TRUE.equals(viewer.report().get("success")))result.put("success",false);}
        if(error!=null){result.put("failure",error.toString());error.printStackTrace();}
        else if(!success)result.put("failure","阶段或成功落盘截图数量不足");
        if(evidence!=null)evidence.finish(result);
        try {Files.writeString(mc.gameDirectory.toPath().resolve(network?"network-client.json":"input-acceptance.json"),new GsonBuilder().setPrettyPrinting().create().toJson(result));}
        catch(Exception failure){failure.printStackTrace();}
        mc.stop();
    }
}
