package dev.matibsc.hexautils.encounter;

import dev.matibsc.hexautils.config.TikiEncounterConfig;
import dev.matibsc.hexautils.entity.GiantAnvilEntity;
import dev.matibsc.hexautils.entity.GuardianTikiEntity;
import dev.matibsc.hexautils.entity.TikiKingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import java.util.EnumSet;

/** Navigation only. Works with any PathAwareEntity implementing TikiKingActor. */
public final class TikiKingController extends Goal {
    private final TikiKingActor actor;
    private int repath;
    private boolean wasReturning;
    public TikiKingController(TikiKingActor actor) { this.actor=actor; setControls(EnumSet.of(Control.MOVE,Control.LOOK,Control.JUMP)); }
    private GuardianTikiEntity guardian() {
        return actor.guardianId()!=null && actor.body().getWorld() instanceof ServerWorld world
                && world.getEntity(actor.guardianId()) instanceof GuardianTikiEntity tiki ? tiki : null;
    }
    @Override public boolean canStart() { var guardian=guardian(); return guardian!=null && guardian.encounter().state().kingActive(); }
    @Override public boolean shouldContinue() { return canStart(); }
    @Override public boolean shouldRunEveryTick() { return true; }
    @Override public void start() { repath=0; wasReturning=false; }
    @Override public void stop() { actor.body().getNavigation().stop(); }
    @Override public void tick() {
        var guardian=guardian(); if(guardian==null)return;
        PathAwareEntity body=actor.body(); var config=TikiEncounterConfig.get();
        boolean returning=guardian.encounter().state().returning();
        if(returning!=wasReturning){ body.getNavigation().stop(); repath=0; wasReturning=returning; }
        if(repath-- > 0 && !body.getNavigation().isIdle())return;
        repath=10;
        if(returning){
            body.getNavigation().startMovingTo(guardian,config.kingReturnSpeed);
            body.getLookControl().lookAt(guardian,30,30); return;
        }
        var players=body.getWorld().getPlayers().stream().filter(p->p.isAlive()&&!p.isSpectator()&&p.squaredDistanceTo(body)<24*24).toList();
        Path bestPath=null; double bestScore=-Double.MAX_VALUE;
        // Reachable candidates, scored away from all players and the flattened guardian, prevent one-player oscillation.
        for(int i=0;i<12;i++){
            double angle=i*Math.PI/6+(body.age/60%2)*Math.PI/12;
            double distance=i%2==0?8:12;
            BlockPos floor=findGround((ServerWorld)body.getWorld(),body.getPos().add(Math.cos(angle)*distance,0,Math.sin(angle)*distance),body.getBlockY());
            if(floor==null)continue;
            Vec3d destination=Vec3d.ofBottomCenter(floor);
            if(!insideFleeArea(destination,guardian,config.kingFleeRadius-1))continue;
            double guardianDistance=destination.distanceTo(guardian.getPos());
            if(guardianDistance<config.kingAvoidGuardianRadius)continue;
            double playerDistance=players.stream().mapToDouble(p->p.getPos().distanceTo(destination)).min().orElse(12);
            double score=playerDistance*2+Math.min(guardianDistance,config.kingAvoidGuardianRadius*2)-body.getPos().distanceTo(destination)*0.1;
            if(score<=bestScore)continue;
            Path path=body.getNavigation().findPathTo(floor,0);
            if(path!=null && path.reachesTarget() && safeFleePath(path,guardian,config.kingAvoidGuardianRadius)){ bestPath=path;bestScore=score; }
        }
        if(bestPath!=null)body.getNavigation().startMovingAlong(bestPath,config.kingFleeSpeed);
    }
    private static boolean safeFleePath(Path path,GuardianTikiEntity guardian,double radius){
        boolean outsideAvoid=false;double previousDistance=0;
        for(int i=0;i<path.getLength();i++){
            var node=path.getNode(i);double dx=node.x+0.5-guardian.getX(),dz=node.z+0.5-guardian.getZ();
            double distance=dx*dx+dz*dz;
            if(distance<radius*radius){
                // If damage pushed the king inside the exclusion zone, permit only routes escaping monotonically.
                if(outsideAvoid||i>0&&distance<previousDistance)return false;
            }else outsideAvoid=true;
            previousDistance=distance;
            double maximum=TikiEncounterConfig.get().kingFleeRadius-0.6;
            // The first path node is the current cell; it can straddle the boundary after a physical clamp.
            if(i>0&&distance>maximum*maximum)return false;
            // Vanilla accepts multi-block falls that a grounded king cannot climb on its return.
            // Keep escape routes reversible: ordinary jumps/steps, never a one-way drop off the arena.
            if(i>0&&Math.abs(node.y-path.getNode(i-1).y)>1)return false;
        }
        return true;
    }
    private static boolean insideFleeArea(Vec3d position,GuardianTikiEntity guardian,double radius){
        double x=position.x-guardian.getX(),z=position.z-guardian.getZ();return x*x+z*z<=radius*radius;
    }
    /** Last physical guard against outward inertia/knockback. RETURN never uses this constraint. */
    public static Vec3d constrainFleeMovement(TikiKingActor actor,Vec3d movement){
        if(!(actor.body().getWorld() instanceof ServerWorld world)||actor.guardianId()==null
                ||!(world.getEntity(actor.guardianId()) instanceof GuardianTikiEntity guardian)||!guardian.encounter().state().fleeing())return movement;
        Vec3d next=actor.body().getPos().add(movement),from=next.subtract(guardian.getPos());
        double radius=TikiEncounterConfig.get().kingFleeRadius-actor.body().getWidth()/2d;
        if(from.horizontalLengthSquared()<=radius*radius)return movement;
        Vec3d target=new Vec3d(guardian.getX()+from.x*radius/from.horizontalLength(),next.y,guardian.getZ()+from.z*radius/from.horizontalLength());
        actor.body().getNavigation().stop();
        return target.subtract(actor.body().getPos());
    }
    public static Vec3d spawnPosition(GuardianTikiEntity guardian, GiantAnvilEntity anvil) {
        double radius=Math.max(TikiEncounterConfig.get().kingAvoidGuardianRadius+2,anvil==null?0:anvil.scale()*0.7+2);
        ServerWorld world=(ServerWorld)guardian.getWorld();
        for(int ring=0;ring<3;ring++)for(int i=0;i<16;i++){
            double a=i*Math.PI/8, r=radius+ring*2;
            BlockPos floor=findGround(world,guardian.getPos().add(Math.cos(a)*r,0,Math.sin(a)*r),guardian.getBlockY());
            if(floor!=null)return Vec3d.ofBottomCenter(floor);
        }
        return null;
    }
    private static BlockPos findGround(ServerWorld world,Vec3d candidate,int y) {
        BlockPos xz=BlockPos.ofFloored(candidate);
        for(int dy=2;dy>=-4;dy--){
            BlockPos pos=new BlockPos(xz.getX(),y+dy,xz.getZ());
            if(world.getWorldBorder().contains(pos) && world.getBlockState(pos.down()).isSolidBlock(world,pos.down())
                    && world.getBlockState(pos).getCollisionShape(world,pos).isEmpty()
                    && world.getBlockState(pos.up()).getCollisionShape(world,pos.up()).isEmpty()
                    && world.getBlockState(pos).getFluidState().isEmpty()
                    && world.isSpaceEmpty(new Box(pos.getX()+0.5-TikiKingEntity.WIDTH/2d, pos.getY(), pos.getZ()+0.5-TikiKingEntity.WIDTH/2d,
                    pos.getX()+0.5+TikiKingEntity.WIDTH/2d, pos.getY()+TikiKingEntity.HEIGHT, pos.getZ()+0.5+TikiKingEntity.WIDTH/2d)))return pos;
        }
        return null;
    }
}
