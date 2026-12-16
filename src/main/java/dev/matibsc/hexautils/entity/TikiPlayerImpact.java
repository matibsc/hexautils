package dev.matibsc.hexautils.entity;

import dev.matibsc.hexautils.network.TikiKnockbackNetwork;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;

/** One outward impulse after accepted damage; keeps vanilla resistance and corrects its packet velocity cap. */
public final class TikiPlayerImpact {
    private TikiPlayerImpact(){}
    public static void push(PlayerEntity player,Vec3d away,double horizontal,double up,double previousY,boolean preserveY){
        away=away.multiply(1,0,1);if(away.lengthSquared()<0.001)away=new Vec3d(1,0,0);
        Vec3d push=away.normalize().multiply(horizontal*(1-player.getAttributeValue(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE)));
        player.setVelocity(push.x,preserveY?previousY:Math.max(0,previousY)+up,push.z);
        player.velocityModified=true;player.velocityDirty=true;
        if(player instanceof ServerPlayerEntity serverPlayer)TikiKnockbackNetwork.queue(serverPlayer);
    }
}
