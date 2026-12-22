package org.scex.sislashblade.acceptance;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.scex.sislashblade.SISlashBlade;
import org.scex.sislashblade.combat.CombatTargets;
import org.scex.sislashblade.combat.ParticleSword;
import org.scex.sislashblade.combat.RevolutionArts;

/** Controlled integrated-server launches, observed through the real client entity tracker and renderer. */
final class ParticleClientAcceptance {
    private static final String[] NAMES={"horizontal","upward","downward"};
    private static final float[] PITCHES={0,-30,30};
    private final ArrayList<UUID> serverEntities=new ArrayList<>(); // Server thread only.
    private final ArrayList<Map<String,Object>> samples=new ArrayList<>();
    private final ArrayList<Map<String,Object>> diagnostics=new ArrayList<>();
    private final Consumer<ServerTickEvent.Post> serverTick=this::serverTick;
    private final Consumer<ProjectileImpactEvent> impact=this::impact;
    private ParticleSword observedSword; // The following observed fields are server-thread only.
    private LivingEntity observedTarget;
    private int observedStage,observedTicks;
    private boolean observedRemoval;
    private int stage=-1,ticks,entityId,movingSamples;
    private boolean ready,requested,done;
    private Throwable setupFailure;
    private Vec3 previousPosition;
    private double minimumAxisDot=1;
    private long lastTickNanos;
    private int minimumFps=Integer.MAX_VALUE;
    private double maximumClientTickGapMs;
    private net.minecraft.world.entity.Entity camera;
    private CameraType previousCameraType;
    ParticleClientAcceptance() {NeoForge.EVENT_BUS.addListener(serverTick);NeoForge.EVENT_BUS.addListener(impact);}
    boolean isDone() {return done;}

    void tick(Minecraft mc,Map<String,Object> report,Consumer<String> capture,Predicate<String> captured) {
        if(done)return;
        if(stage<0) {report.put("particle_server_client_flight",samples);report.put("particle_flight_diagnostics",diagnostics);start(mc,0);return;}
        long now=System.nanoTime();
        if(lastTickNanos!=0)maximumClientTickGapMs=Math.max(maximumClientTickGapMs,(now-lastTickNanos)/1_000_000.0);
        lastTickNanos=now;minimumFps=Math.min(minimumFps,mc.getFps());
        if(setupFailure!=null)throw new IllegalStateException("server particle fixture failed: "+NAMES[stage],setupFailure);
        if(++ticks>300)throw new IllegalStateException("server/client particle scene timed out: "+NAMES[stage]);
        if(!ready)return;
        var entity=mc.level.getEntity(entityId);
        String screenshot="particle-flight-"+stage+"-"+NAMES[stage]+".png";
        if(requested && captured.test(screenshot)) {
            samples.add(Map.of("scene",NAMES[stage],"server_pitch",PITCHES[stage],"tracked_entity_id",entityId,
                "moving_samples",movingSamples,"minimum_model_axis_dot_velocity",minimumAxisDot,"screenshot",screenshot));
            diagnostics.add(Map.of("scene",NAMES[stage],"event","client_complete","minimum_fps",minimumFps,
                "maximum_client_tick_gap_ms",maximumClientTickGapMs,"client_ticks",ticks));
            if(stage+1==NAMES.length) {cleanup(mc);done=true;return;}
            start(mc,stage+1);return;
        }
        if(!(entity instanceof ParticleSword sword)) {
            if(previousPosition!=null && !requested) {
                diagnostics.add(Map.of("scene",NAMES[stage],"event","client_entity_missing","last_position",vector(previousPosition),
                    "moving_samples",movingSamples,"minimum_fps",minimumFps,"maximum_client_tick_gap_ms",maximumClientTickGapMs));
                throw new IllegalStateException("tracked sword disappeared before flight sampling: "+NAMES[stage]);
            }
            return;
        }
        var renderer=mc.getEntityRenderDispatcher().getRenderer(sword);
        if(!(renderer instanceof mods.flammpfeil.slashblade.client.renderer.entity.SummonedSwordRenderer<?>))
            throw new IllegalStateException("unexpected particle renderer: "+renderer.getClass().getName());
        Vec3 position=sword.position(),velocity=sword.getDeltaMovement();
        if(previousPosition!=null && position.distanceToSqr(previousPosition)>1e-6 && velocity.lengthSqr()>1e-6) {
            // Native ss.obj uses Z as its long axis. Its renderer applies Y(yaw-90),
            // Z(pitch), X(roll), Y(90), so roll does not change this final long axis.
            double yaw=Math.toRadians(sword.getYRot()),pitch=Math.toRadians(sword.getXRot());
            Vec3 modelAxis=new Vec3(Math.sin(yaw)*Math.cos(pitch),Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch));
            double dot=modelAxis.dot(velocity.normalize());minimumAxisDot=Math.min(minimumAxisDot,dot);
            if(dot<0.98)throw new IllegalStateException("particle model axis disagrees with tracked velocity: "+NAMES[stage]+" dot="+dot);
            movingSamples++;
            if(movingSamples>=3 && !requested) {requested=true;capture.accept(screenshot);}
        }
        previousPosition=position;
    }

    private void start(Minecraft mc,int next) {
        stage=next;ticks=0;movingSamples=0;minimumAxisDot=1;previousPosition=null;ready=false;requested=false;setupFailure=null;
        lastTickNanos=0;minimumFps=Integer.MAX_VALUE;maximumClientTickGapMs=0;
        if(previousCameraType==null)previousCameraType=mc.options.getCameraType();
        var server=mc.getSingleplayerServer();UUID playerId=mc.player.getUUID();
        server.execute(()->{
            try {
            var world=server.overworld();removeServerEntities(world);
            var player=server.getPlayerList().getPlayer(playerId);
            if(player==null)return;
            var center=world.getSharedSpawnPos().atY(260);
            var oldStart=new Vec3(center.getX()+0.5,180+player.getEyeHeight(),center.getZ()+0.5);
            var oldEnd=oldStart.add(Vec3.directionFromRotation(PITCHES[next],0).scale(24));
            var oldHit=world.clip(new ClipContext(oldStart,oldEnd,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player));
            emit(Map.of("scene",NAMES[next],"event","legacy_height_preflight","start",vector(oldStart),"end",vector(oldEnd),
                "hit_type",oldHit.getType().name(),"hit_position",vector(oldHit.getLocation()),
                "block",world.getBlockState(oldHit.getBlockPos()).toString()));
            player.setGameMode(GameType.CREATIVE);player.getAbilities().flying=true;player.onUpdateAbilities();
            player.teleportTo(world,center.getX()+0.5,260,center.getZ()+0.5,java.util.Set.of(),0,PITCHES[next]);
            player.setYRot(0);player.setXRot(PITCHES[next]);
            player.getInventory().selected=0;
            player.getInventory().setItem(0,SISlashBlade.BLADES.get("trblade_first").get().getDefaultInstance());
            player.inventoryMenu.broadcastChanges();
            var target=EntityType.ZOMBIE.create(world);
            if(target==null)throw new IllegalStateException("particle scene target creation");
            target.setNoAi(true);target.setNoGravity(true);target.setInvulnerable(true);
            target.setPos(player.getEyePosition().add(player.getLookAngle().scale(24)));
            // Explicit fixture preparation; unloaded-boundary behavior is tested separately.
            world.getChunk(target.blockPosition());
            if(!world.addFreshEntity(target))throw new IllegalStateException("particle scene target registration");
            serverEntities.add(target.getUUID());
            var sword=RevolutionArts.spawnSword(player,target,1,20,100,0x55ccff);
            sword.setCustomName(Component.literal("SCEX-flight-"+NAMES[next]));serverEntities.add(sword.getUUID());
            var from=sword.position();var to=target.getEyePosition();
            // This visual fixture requires an empty, loaded flight lane. It must not
            // silently reuse the item-display platform at Y=179 from an older run.
            for(int step=0;step<=8;step++)world.getChunk(net.minecraft.core.BlockPos.containing(from.lerp(to,step/8.0)));
            var flightHit=CombatTargets.clipLoaded(world,from,to,sword).orElseThrow(()->new IllegalStateException("flight lane remained unloaded"));
            emit(Map.of("scene",NAMES[next],"event","flight_preflight","start",vector(from),"end",vector(to),
                "hit_type",flightHit.getType().name(),"hit_position",vector(flightHit.getLocation()),"lane_loaded",true));
            if(flightHit.getType()!=HitResult.Type.MISS)throw new IllegalStateException("visual flight lane hits "+flightHit.getBlockPos());
            observedSword=sword;observedTarget=target;observedStage=next;observedTicks=0;observedRemoval=false;
            int tracked=sword.getId();
            mc.execute(()->{try {installSideCamera(mc,from,to);entityId=tracked;ready=true;} catch(Throwable failure) {setupFailure=failure;}});
            } catch(Throwable failure) {mc.execute(()->setupFailure=failure);}
        });
    }

    void cleanup(Minecraft mc) {
        NeoForge.EVENT_BUS.unregister(serverTick);NeoForge.EVENT_BUS.unregister(impact);
        mc.setCameraEntity(mc.player);
        if(camera!=null) {camera.discard();camera=null;}
        if(previousCameraType!=null)mc.options.setCameraType(previousCameraType);
        var server=mc.getSingleplayerServer();
        if(server!=null)server.execute(()->removeServerEntities(server.overworld()));
    }
    private void removeServerEntities(net.minecraft.server.level.ServerLevel world) {
        observedSword=null;observedTarget=null;
        for(UUID id:serverEntities) {var entity=world.getEntity(id);if(entity!=null)entity.discard();}
        serverEntities.clear();
    }
    private static List<Double> vector(Vec3 value) {return List.of(value.x,value.y,value.z);}
    private void installSideCamera(Minecraft mc,Vec3 from,Vec3 to) {
        if(camera!=null)camera.discard();
        var observer=EntityType.ARMOR_STAND.create(mc.level);
        if(observer==null)throw new IllegalStateException("flight observer creation failed");
        Vec3 aim=from.add(to.subtract(from).normalize().scale(7));
        Vec3 eye=aim.add(6,0,0),direction=aim.subtract(eye);
        observer.setPos(eye.subtract(0,observer.getEyeHeight(),0));
        observer.xo=observer.getX();observer.yo=observer.getY();observer.zo=observer.getZ();
        float yaw=(float)Math.toDegrees(Math.atan2(-direction.x,direction.z));
        float pitch=(float)-Math.toDegrees(Math.atan2(direction.y,direction.horizontalDistance()));
        observer.setYRot(yaw);observer.yRotO=yaw;observer.setYHeadRot(yaw);observer.yHeadRotO=yaw;
        observer.setXRot(pitch);observer.xRotO=pitch;observer.setNoGravity(true);
        // This observer exists only as the local render camera, never in the world
        // entity list or on the server. The caster and the sword keep their real path.
        camera=observer;mc.setCameraEntity(observer);mc.options.setCameraType(CameraType.FIRST_PERSON);
        diagnostics.add(Map.of("scene",NAMES[stage],"event","side_camera","eye",vector(eye),"aim",vector(aim)));
    }
    private void emit(Map<String,Object> entry) {Minecraft.getInstance().execute(()->diagnostics.add(entry));}
    private void serverTick(ServerTickEvent.Post event) {
        if(observedSword==null || observedRemoval)return;
        var sword=observedSword;var entry=new LinkedHashMap<String,Object>();
        entry.put("scene",NAMES[observedStage]);entry.put("event","server_tick");entry.put("tick",++observedTicks);
        entry.put("position",vector(sword.position()));entry.put("velocity",vector(sword.getDeltaMovement()));
        entry.put("loaded",sword.level().hasChunkAt(sword.blockPosition()));
        entry.put("next_segment_loaded",CombatTargets.loadedSegment(sword.level(),sword.position(),sword.position().add(sword.getDeltaMovement().scale(1.1))));
        entry.put("owner_alive",sword.getOwner()!=null && sword.getOwner().isAlive());
        entry.put("target_alive",observedTarget!=null && observedTarget.isAlive());
        entry.put("removed",sword.isRemoved());
        entry.put("removal_reason",sword.getRemovalReason()==null?"none":sword.getRemovalReason().name());
        observedRemoval=sword.isRemoved();emit(entry);
    }
    private void impact(ProjectileImpactEvent event) {
        if(event.getProjectile()!=observedSword)return;
        var hit=event.getRayTraceResult();var entry=new LinkedHashMap<String,Object>();
        entry.put("scene",NAMES[observedStage]);entry.put("event","projectile_impact");
        entry.put("type",hit.getType().name());entry.put("position",vector(hit.getLocation()));
        if(hit instanceof net.minecraft.world.phys.BlockHitResult block)
            entry.put("block",observedSword.level().getBlockState(block.getBlockPos()).toString());
        if(hit instanceof net.minecraft.world.phys.EntityHitResult entity)entry.put("entity",entity.getEntity().getType().toString());
        emit(entry);
    }
}
