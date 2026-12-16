package dev.matibsc.hexautils.client.vfx;

import dev.matibsc.hexautils.encounter.TikiPulseMotion;
import dev.matibsc.hexautils.network.TikiPulsePayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.render.*;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.world.ClientWorld;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;
import java.util.*;

/** Pixels on the authoritative expanding damage front, including the wave left by a despawned king. */
public final class TikiKingPulseVfx {
    private static final int MAX_PULSES=8;
    private static final Map<UUID,Long> seen=new HashMap<>();
    private static final ArrayDeque<Pulse> pulses=new ArrayDeque<>();
    private static ClientWorld world;
    private record Pulse(Vec3d origin,long start,int count,float radius,int duration){}
    private TikiKingPulseVfx(){}
    public static void initialize(){
        var allocator=new BufferAllocator(262144);
        var buffers=VertexConsumerProvider.immediate(allocator);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client->allocator.close());
        ClientPlayNetworking.registerGlobalReceiver(TikiPulsePayload.ID,(payload,context)->{
            var client=context.client();
            if(client.world==null||!client.world.getRegistryKey().getValue().equals(payload.dimension()))return;
            if(world!=client.world){world=client.world;seen.clear();pulses.clear();}
            if(seen.putIfAbsent(payload.id(),payload.start())!=null)return;
            pulses.addLast(new Pulse(payload.origin(),payload.start(),payload.count(),payload.radius(),payload.duration()));
            if(pulses.size()>MAX_PULSES)pulses.removeFirst();
        });
        ClientTickEvents.END_CLIENT_TICK.register(client->{
            if(client.world!=world){world=client.world;seen.clear();pulses.clear();}
            if(world==null||client.player==null)return;
            pulses.removeIf(p->world.getTime()-p.start>=p.duration);
            if(seen.size()>64)seen.entrySet().removeIf(entry->world.getTime()-entry.getValue()>80);
        });
        WorldRenderEvents.AFTER_ENTITIES.register(context->{
            if(world==null||context.world()!=world||pulses.isEmpty()||context.matrixStack()==null)return;
            var camera=context.camera();Vec3d cameraPos=camera.getPos();
            var right=new Vector3f(1,0,0).rotate(camera.getRotation());var up=new Vector3f(0,1,0).rotate(camera.getRotation());
            var matrices=context.matrixStack();matrices.push();matrices.translate(-cameraPos.x,-cameraPos.y,-cameraPos.z);
            var m=matrices.peek().getPositionMatrix();var v=buffers.getBuffer(RenderLayer.getLightning());
            double now=world.getTime()+context.tickCounter().getTickDelta(false);
            for(Pulse pulse:pulses){
                double t=(now-pulse.start)/pulse.duration;if(t<0||t>=1)continue;
                double front=TikiPulseMotion.radius(now-pulse.start,pulse.radius,pulse.duration);
                for(int i=0;i<pulse.count;i++){
                    Vec3d position=pulse.origin.add(TikiPulseMotion.direction(i,pulse.count).multiply(front));
                    float size=(float)((0.08+(i%5)*0.016)*(1-t*0.35)),alpha=(float)Math.min(1,(1-t)*3);
                    int color=switch(i%6){case 0->0xFFF0FF;case 1->0xEE56DE;case 2->0xCD68FF;default->0x9E32D5;};
                    for(int arm=0;arm<2;arm++){
                        float w=size*(arm==0?2:0.65f),h=size*(arm==0?0.65f:2);
                        for(int corner=0;corner<4;corner++){
                            float a=(corner==0||corner==3)?-w:w,b=(corner<2)?-h:h;
                            v.vertex(m,(float)(position.x+right.x*a+up.x*b),(float)(position.y+right.y*a+up.y*b),(float)(position.z+right.z*a+up.z*b))
                                    .color(color>>16&255,color>>8&255,color&255,(int)(alpha*255));
                        }
                    }
                }
            }
            buffers.draw();matrices.pop();
        });
    }
}
