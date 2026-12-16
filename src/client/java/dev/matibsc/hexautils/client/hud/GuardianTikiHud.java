package dev.matibsc.hexautils.client.hud;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.platform.GlStateManager;
import dev.matibsc.hexautils.config.GuardianTikiConfig;
import dev.matibsc.hexautils.entity.GuardianTikiEntity;
import dev.matibsc.hexautils.encounter.TikiKingActor;
import dev.matibsc.hexautils.entity.titan.LimboTitanEntity;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import java.util.UUID;

/** A single HUD slot switches actor without resetting the king's persistent health. */
public final class GuardianTikiHud {
    private static final int CANVAS_WIDTH=1015,CANVAS_HEIGHT=168;
    private static final Identifier GUARDIAN_FRAME=id("guardian_tiki_bossbar_frame"), GUARDIAN_FILL=id("guardian_tiki_bossbar_fill");
    private static final Identifier KING_FRAME=id("tiki_king_bossbar_frame"), KING_FILL=id("tiki_king_bossbar_fill");
    private static final Identifier TITAN_FRAME=id("limbo_titan_bossbar_frame"), TITAN_FILL=id("limbo_titan_bossbar_fill");
    private static ClientWorld world;
    private static GuardianTikiEntity guardian;
    private static TikiKingActor king;
    private static LimboTitanEntity titan;
    private static UUID displayed;
    private static int selectionTicks;
    private static float displayedHealth;
    private static long lastFrame;
    private GuardianTikiHud(){}
    private static Identifier id(String name){return Identifier.of("hexautils","textures/gui/"+name+".png");}
    public static void initialize(){
        ClientTickEvents.END_CLIENT_TICK.register(GuardianTikiHud::tick);
        HudRenderCallback.EVENT.register((context,tickCounter)->render(context));
    }
    private static void clear(){world=null;guardian=null;king=null;titan=null;displayed=null;selectionTicks=10;lastFrame=0;}
    private static void tick(MinecraftClient client){
        if(client.world==null||client.player==null){clear();return;}
        if(world!=client.world){clear();world=client.world;}
        double range=GuardianTikiConfig.get().bossbarRange;
        int titanRange=LimboTitanEntity.BOSSBAR_RANGE;
        if(titan!=null&&(titan.isRemoved()||!titan.isAlive()||titan.squaredDistanceTo(client.player)>titanRange*titanRange))titan=null;
        if(guardian!=null&&(guardian.isRemoved()||guardian.squaredDistanceTo(client.player)>range*range)){guardian=null;king=null;}
        if(++selectionTicks>=10){
            selectionTicks=0;
            titan=world.getEntitiesByClass(LimboTitanEntity.class,client.player.getBoundingBox().expand(titanRange),
                    t->t.isAlive()&&!t.isRemoved()&&t.squaredDistanceTo(client.player)<=titanRange*titanRange).stream()
                    .min(java.util.Comparator.comparingDouble(t->t.squaredDistanceTo(client.player))).orElse(null);
            if(guardian==null||guardian.isAlive()){
                GuardianTikiEntity nearest=guardian;
                double best=nearest==null?range*range:nearest.squaredDistanceTo(client.player);
                for(var candidate:world.getEntitiesByClass(GuardianTikiEntity.class,client.player.getBoundingBox().expand(range),t->t.isAlive()&&!t.isRemoved())){
                    double distance=candidate.squaredDistanceTo(client.player);
                    if(distance<=best){nearest=candidate;best=distance;}
                }
                if(nearest!=guardian){guardian=nearest;king=null;}
            }
        }
        if(guardian!=null&&!guardian.isCrushed()){king=null;return;}
        if(king!=null&&(king.body().isRemoved()||king.healthFraction()<=0||king.body().squaredDistanceTo(client.player)>range*range
                || guardian!=null&&!guardian.getUuid().equals(king.guardianId())))king=null;
        // A fleeing king can remain near the player after its guardian leaves the HUD radius.
        if(king==null)for(var entity:world.getEntitiesByClass(PathAwareEntity.class,client.player.getBoundingBox().expand(range),
                e->e instanceof TikiKingActor actor&&actor.guardianId()!=null&&actor.healthFraction()>0
                        &&(guardian==null||guardian.getUuid().equals(actor.guardianId()))&&!e.isRemoved())){
            if(entity.squaredDistanceTo(client.player)<=range*range){king=(TikiKingActor)entity;break;}
        }
    }
    private static void render(DrawContext context){
        var client=MinecraftClient.getInstance();
        if(guardian==null&&king==null&&titan==null||client.player==null||client.world==null||client.options.hudHidden)return;
        boolean kingMode=guardian==null||guardian.isCrushed();
        boolean validKing=king!=null&&king.healthFraction()>0&&!king.body().isRemoved();
        double tikiDistance=kingMode?(validKing?king.body().squaredDistanceTo(client.player):Double.POSITIVE_INFINITY)
                :guardian.squaredDistanceTo(client.player);
        boolean titanMode=titan!=null&&titan.squaredDistanceTo(client.player)<tikiDistance;
        if(!titanMode&&kingMode&&!validKing){displayed=null;return;}
        UUID actor=titanMode?titan.getUuid():kingMode?king.body().getUuid():guardian.getUuid();
        float target=Math.clamp(titanMode?titan.effectiveHealthFraction():kingMode?king.healthFraction():guardian.effectiveHealthFraction(),0,1);
        long now=Util.getMeasuringTimeMs();
        if(!actor.equals(displayed)){displayed=actor;displayedHealth=target;lastFrame=now;}
        var config=GuardianTikiConfig.get();
        long elapsed=Math.min(250,Math.max(0,now-lastFrame));lastFrame=now;
        if(!client.isPaused()){
            displayedHealth+=(target-displayedHealth)*(float)(1-Math.pow(1-config.bossbarSmoothing,elapsed/50d));
            if(Math.abs(target-displayedHealth)<0.0005f)displayedHealth=target;
        }
        float scale=(float)Math.min(config.bossbarScale,Math.max(0.01,(context.getScaledWindowWidth()-16d)/CANVAS_WIDTH));
        int x=Math.min(config.bossbarPositionX,Math.max(0,context.getScaledWindowWidth()-(int)Math.ceil(CANVAS_WIDTH*scale)));
        int y=Math.min(config.bossbarPositionY,Math.max(0,context.getScaledWindowHeight()-(int)Math.ceil(CANVAS_HEIGHT*scale)));
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        context.getMatrices().push();context.getMatrices().translate(x,y,0);context.getMatrices().scale(scale,scale,1);
        if(titanMode){
            // One shared HUD slot uses the same width, position, smoothing and health scissor as the Tiki bars.
            float sourceX=1015f/2022,sourceY=124f/220;
            context.getMatrices().scale(sourceX,sourceY,1);
            context.drawTexture(TITAN_FRAME,0,0,0,0,2022,302,2022,302);
            if(displayedHealth>0){
                context.enableScissor((int)Math.floor(x+215*sourceX*scale),(int)Math.floor(y+64*sourceY*scale),
                        (int)Math.ceil(x+(215+1758*displayedHealth)*sourceX*scale),(int)Math.ceil(y+152*sourceY*scale));
                context.getMatrices().push();context.getMatrices().translate(215,64,0);
                context.getMatrices().scale(1,88f/98,1);
                context.drawTexture(TITAN_FILL,0,0,0,0,1758,98,1758,98);
                context.getMatrices().pop();context.disableScissor();
                // The supplied frame has teeth and skulls reaching into its opaque bar interior.
                // Screen blending keeps the dark interior transparent while restoring its bright bone ornaments.
                RenderSystem.blendFunc(GlStateManager.SrcFactor.ONE,GlStateManager.DstFactor.ONE_MINUS_SRC_COLOR);
                titanDetail(context,215,64,160,36,x,y,scale,sourceX,sourceY);
                titanDetail(context,280,113,125,89,x,y,scale,sourceX,sourceY);
                titanDetail(context,732,110,100,97,x,y,scale,sourceX,sourceY);
                titanDetail(context,1620,64,130,36,x,y,scale,sourceX,sourceY);
                titanDetail(context,1620,113,146,89,x,y,scale,sourceX,sourceY);
                titanDetail(context,1870,64,108,154,x,y,scale,sourceX,sourceY);
                RenderSystem.defaultBlendFunc();
            }
        }else if(kingMode){
            // Keep the same 1015x124 visible footprint; the frame's bottom 40px are transparent.
            context.getMatrices().scale(1015f/1011,124f/115,1);
            context.drawTexture(KING_FRAME,0,0,0,0,1011,155,1011,155);
            if(displayedHealth>0){
                // The new fill is a standalone 893x41 strip, matching the frame's useful interior.
                int left=(int)Math.floor(x+109*1015d/1011*scale),top=(int)Math.floor(y+37*124d/115*scale);
                int right=(int)Math.ceil(x+(109+893*displayedHealth)*1015d/1011*scale),bottom=(int)Math.ceil(y+78*124d/115*scale);
                context.enableScissor(left,top,right,bottom);
                context.drawTexture(KING_FILL,109,37,0,0,893,41,893,41);context.disableScissor();
            }
        }else{
            context.drawTexture(GUARDIAN_FRAME,0,0,0,0,1015,168,1015,168);
            if(displayedHealth>0){
                context.enableScissor((int)Math.floor(x+112*scale),(int)Math.floor(y+43*scale),
                        (int)Math.ceil(x+(112+881*displayedHealth)*scale),(int)Math.ceil(y+87*scale));
                context.drawTexture(GUARDIAN_FILL,112,43,0,0,881,44,881,44);context.disableScissor();
            }
        }
        context.getMatrices().pop();RenderSystem.disableBlend();
    }

    private static void titanDetail(DrawContext context,int left,int top,int width,int height,
            int x,int y,float scale,float sourceX,float sourceY){
        context.enableScissor((int)Math.floor(x+left*sourceX*scale),(int)Math.floor(y+top*sourceY*scale),
                (int)Math.ceil(x+(left+width)*sourceX*scale),(int)Math.ceil(y+(top+height)*sourceY*scale));
        context.drawTexture(TITAN_FRAME,0,0,0,0,2022,302,2022,302);context.disableScissor();
    }
}
