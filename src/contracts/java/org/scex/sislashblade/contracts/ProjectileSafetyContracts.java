package org.scex.sislashblade.contracts;

import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.scex.sislashblade.SISlashBlade;
import org.scex.sislashblade.combat.CombatTargets;
import org.scex.sislashblade.combat.ParticleSword;
import org.scex.sislashblade.combat.RevolutionArts;

/** Loaded-boundary flight and initial server orientation, using real projectile ticks. */
final class ProjectileSafetyContracts {
    private static void check(boolean value,String message) {if(!value)throw new AssertionError(message);}
    static void run(ServerLevel world,Map<String,Object> results) {
        var owner=new net.neoforged.neoforge.common.util.FakePlayer(world,
            new com.mojang.authlib.GameProfile(UUID.randomUUID(),"SIProjectileSafety"));
        Vec3 origin=world.getSharedSpawnPos().getCenter().add(0,80,0);
        owner.setPos(origin);owner.setItemSlot(EquipmentSlot.MAINHAND,SISlashBlade.BLADES.get("trblade_first").get().getDefaultInstance());
        check(world.addFreshEntity(owner),"projectile safety owner registration");
        try {
            check(CombatTargets.loadedSegment(world,origin,origin.add(0,0,0.1)),"positive loaded-segment fixture");
            for(float yaw:new float[]{0,90,180,-90})for(float pitch:new float[]{-30,0,30}) {
                owner.setYRot(yaw);owner.setXRot(pitch);
                var sword=new ParticleSword(RevolutionArts.SWORD.get(),world);
                sword.setOwner(owner);sword.setPos(origin);sword.configure(owner,2,8);
                Vec3 expected=owner.getLookAngle().normalize();
                check(sword.getDeltaMovement().normalize().dot(expected)>0.9999,"initial projectile velocity differs from aim");
                double sy=Math.toRadians(sword.getYRot()),sp=Math.toRadians(sword.getXRot());
                Vec3 renderedAxis=new Vec3(Math.sin(sy)*Math.cos(sp),Math.sin(sp),Math.cos(sy)*Math.cos(sp));
                check(renderedAxis.dot(expected)>0.9999,"initial projectile model axis differs from flight");
                sword.tick();check(sword.position().distanceToSqr(origin)<1e-10,"delayed projectile moved before launch");
                sword.discard();
            }
            Vec3 unloaded=null;
            for(int offset=1;offset<=256;offset++) {
                Vec3 candidate=origin.add(offset*16,0,0);
                if(!world.hasChunkAt(BlockPos.containing(candidate))){unloaded=candidate;break;}
            }
            check(unloaded!=null,"no unloaded flight boundary found within fixture range");
            BlockPos endpoint=BlockPos.containing(unloaded);
            int[] chunkLoads={0};
            java.util.function.Consumer<ChunkEvent.Load> listener=event->{if(event.getLevel()==world)chunkLoads[0]++;};
            NeoForge.EVENT_BUS.addListener(listener);
            var crossing=new ParticleSword(RevolutionArts.SWORD.get(),world);
            try {
                check(!CombatTargets.loadedSegment(world,origin,unloaded),"unloaded segment incorrectly accepted");
                crossing.setOwner(owner);crossing.setPos(origin);crossing.configure(owner,0,40);
                crossing.setDeltaMovement(unloaded.subtract(origin));crossing.tick();
                check(crossing.isRemoved(),"boundary-crossing projectile was not stopped");
                check(chunkLoads[0]==0 && !world.hasChunkAt(endpoint),"projectile loaded a previously unloaded chunk");
            } finally {crossing.discard();NeoForge.EVENT_BUS.unregister(listener);}
            results.put("projectile_initial_axis_delay_and_unloaded_boundary",true);
        } finally {owner.discard();}
    }
}
