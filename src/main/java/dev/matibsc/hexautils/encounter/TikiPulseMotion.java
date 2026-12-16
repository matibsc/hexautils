package dev.matibsc.hexautils.encounter;

import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/** The same expanding spherical front for authoritative hits and client pixels. */
public final class TikiPulseMotion {
    private TikiPulseMotion(){}
    public static double radius(double age,double maximum,int duration){return maximum*Math.clamp(age/duration,0,1);}
    public static Vec3d direction(int index,int count){
        double rise=index%4==0?0.025:0.12+(index%11)/11d*0.8;
        double angle=index*2.399963229728653;
        return new Vec3d(Math.cos(angle),rise,Math.sin(angle)).normalize();
    }
    public static boolean crosses(Box box,Vec3d origin,double previous,double current){
        double dx=Math.max(Math.max(box.minX-origin.x,origin.x-box.maxX),0);
        double dy=Math.max(Math.max(box.minY-origin.y,origin.y-box.maxY),0);
        double dz=Math.max(Math.max(box.minZ-origin.z,origin.z-box.maxZ),0);
        double fx=Math.max(Math.abs(box.minX-origin.x),Math.abs(box.maxX-origin.x));
        double fy=Math.max(Math.abs(box.minY-origin.y),Math.abs(box.maxY-origin.y));
        double fz=Math.max(Math.abs(box.minZ-origin.z),Math.abs(box.maxZ-origin.z));
        return dx*dx+dy*dy+dz*dz<=current*current&&fx*fx+fy*fy+fz*fz>=previous*previous;
    }
}
