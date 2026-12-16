package dev.matibsc.hexautils.entity;

import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import java.util.*;

/** Deterministic sword fronts shared by rendering and server swept collision. */
public final class TikiSpinWave {
    public static final int LIFE=30,SPARKS=9,MAX_ACTIVE=3;
    public final Vec3d origin;
    public final long start;
    public final double seed,speed,radius,facing,intensity;
    public final int count;
    private final ArcBase[] arcs;
    private final SparkBase[] sparks;
    private record ArcBase(Vec3d velocity,double height,double radius,double angle,double span,double width,double tiltX,double tiltZ){}
    private record SparkBase(Vec3d spawn,Vec3d velocity,double size,int color){}
    public record Arc(Vec3d center,Vec3d velocity,double radius,double angle,double span,double width,double tiltX,double tiltZ){
        public Vec3d point(double fraction){
            double a=angle+(fraction-0.5)*span,x=Math.cos(a)*radius,z=Math.sin(a)*radius;
            return center.add(x,x*tiltX+z*tiltZ,z);
        }
    }
    public record Spark(Vec3d position,Vec3d velocity,double size,int color){}
    private record Segment(Vec3d from,Vec3d to,double thickness){}
    public static final class HitShape {
        private final Box bounds;
        private final List<Segment> segments;
        private HitShape(List<Segment> segments){
            this.segments=segments;Box total=null;
            for(var segment:segments){Box b=new Box(segment.from,segment.to).expand(segment.thickness);total=total==null?b:total.union(b);}
            bounds=total;
        }
        public boolean touches(Box player){
            if(!bounds.intersects(player))return false;
            for(var segment:segments){Box expanded=player.expand(segment.thickness);
                if(expanded.contains(segment.from)||expanded.contains(segment.to)||expanded.raycast(segment.from,segment.to).isPresent())return true;
            }
            return false;
        }
    }
    public TikiSpinWave(GuardianTikiEntity tiki){
        origin=tiki.attackOrigin();start=tiki.attackStart();seed=(tiki.getUuid().getLeastSignificantBits()^start)&0xFFFF;
        speed=tiki.attackSpeed();radius=tiki.attackRadius();facing=Math.toRadians(tiki.attackYaw())+Math.PI*0.5-0.4;
        intensity=tiki.attackVfxIntensity();count=tiki.attackVfxDensity()*3;
        arcs=new ArcBase[count*3];sparks=new SparkBase[count*SPARKS];
        for(int section=0;section<count;section++){
            double angle=facing+TikiAttackMotion.sweepProgress(birth(section),speed)*Math.PI*2;
            for(int layer=0;layer<3;layer++){
                double noise=variation(seed,section*13+layer+7),a=angle+(noise-0.5)*0.20,tilt=layer==0?0.04:0.24;
                double height=layer==0?0.10+noise*0.35:layer==1?0.65+noise*0.8:1.4+noise*1.1;
                arcs[section*3+layer]=new ArcBase(TikiAttackMotion.spinVelocity(a,(0.14+noise*0.19)*intensity,0.035+noise*0.08,
                        layer==0?0.025+noise*0.025:0.07+noise*0.085),height,radius*(0.56+noise*0.38),a,0.24+noise*0.55,
                        (0.12+noise*0.30)*intensity,(noise-0.5)*tilt,(variation(seed,section+layer+120)-0.5)*tilt);
            }
            for(int i=0;i<SPARKS;i++){
                double noise=variation(seed,section*13+i+1),a=angle+(noise-0.5)*0.55,r=radius*(0.58+noise*0.4);
                sparks[section*SPARKS+i]=new SparkBase(origin.add(Math.cos(a)*r,0.12+noise*(i<5?0.7:2.2),Math.sin(a)*r),
                        TikiAttackMotion.spinVelocity(a,(0.23+noise*0.28)*intensity,0.05+noise*0.10,i<5?0.035+noise*0.06:0.13+noise*0.10),
                        (0.075+noise*0.085)*intensity,i%3==0?0xFFAE35:0xFFF4BE);
            }
        }
    }
    public double birth(int section){return TikiAttackMotion.sectionBirth(section,count,speed);}
    public double reach(){return radius+LIFE*(0.51*intensity+0.15)+3;}
    public Arc arc(int section,int layer,double local){
        var a=arcs[section*3+layer];return new Arc(origin.add(a.velocity.multiply(local)).add(0,a.height,0),a.velocity,a.radius,a.angle,a.span,
                a.width*(1-local/LIFE*0.65),a.tiltX,a.tiltZ);
    }
    public Spark spark(int section,int index,double local){
        var s=sparks[section*SPARKS+index];Vec3d position=s.spawn.add(s.velocity.multiply(local)).add(0,-0.002*local*local,0);
        return new Spark(new Vec3d(position.x,Math.max(origin.y+0.08,position.y),position.z),s.velocity.add(0,-0.004*local,0),s.size,s.color);
    }
    public List<HitShape> hitShapes(double previousAge,double age,double cutoff){
        var shapes=new ArrayList<HitShape>();
        for(int section=0;section<count;section++){
            double birth=birth(section);if(birth>cutoff||age<birth||previousAge-birth>=LIFE)continue;
            double previous=Math.max(0,previousAge-birth),local=Math.min(LIFE-0.0001,age-birth);
            for(int layer=0;layer<3;layer++){
                Arc a=arc(section,layer,previous),b=arc(section,layer,local);double thickness=Math.max(a.width,b.width)+0.08;
                var segments=new ArrayList<Segment>(25);
                Vec3d prev=a.point(0),now=b.point(0);segments.add(new Segment(prev,now,thickness));
                for(int i=1;i<=8;i++){
                    Vec3d nextPrev=a.point(i/8d),next=b.point(i/8d);
                    segments.add(new Segment(now,next,thickness));segments.add(new Segment(prev,nextPrev,thickness));
                    segments.add(new Segment(nextPrev,next,thickness));prev=nextPrev;now=next;
                }
                shapes.add(new HitShape(segments));
            }
            for(int spark=0;spark<SPARKS;spark++){
                var a=spark(section,spark,previous);var b=spark(section,spark,local);
                shapes.add(new HitShape(List.of(new Segment(a.position,b.position,a.size*3.6))));
            }
        }
        return shapes;
    }
    public static double variation(double seed,int index){double value=Math.sin(seed*0.017+index*127.1)*43758.5453;return value-Math.floor(value);}
}
