package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.core.MilitaryVisualTheme;
import fr.reapxr.games.core.MilitaryVisualAssets;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import static fr.reapxr.games.core.MilitaryVisualTheme.*;

/** Client-only native candidate. Keeps Button keyboard navigation, narration and activation. */
final class MilitaryTheme {
    private MilitaryTheme() {}
    static void rounded(GuiGraphics g,int x,int y,int w,int h,int radius,int color){
        for(var b:MilitaryVisualTheme.rounded(w,h,radius))g.fill(x+b.x(),y+b.y(),x+b.x()+b.width(),y+b.y()+b.height(),color);
    }
    static void panel(GuiGraphics g,int x,int y,int w,int h,int radius,int color,int border){
        if(w<=0||h<=0)return;
        rounded(g,x,y,w,h,radius,border);
        if(w>2&&h>2)rounded(g,x+1,y+1,w-2,h-2,Math.max(0,radius-1),color);
    }
    static void background(GuiGraphics g,int w,int h){
        g.fill(0,0,w,h,BACKGROUND);
        g.fill(0,0,w,Math.min(22,h),0xFF202226);
        if(h>=22)g.fill(0,21,w,22,BORDER);
    }
    static void texture(GuiGraphics g,MilitaryVisualAssets.Texture t,int x,int y,int w,int h){
        if(w<=0||h<=0)return;
        var location=ResourceLocation.fromNamespaceAndPath("reapxr",t.path());
        g.blit(location,x,y,w,h,0f,0f,t.width(),t.height(),t.width(),t.height());
    }
    static Button button(String text,int x,int y,int w,int h,Runnable action){return new StyledButton(x,y,w,h,Component.literal(text),action);}
    private static final class StyledButton extends Button {
        StyledButton(int x,int y,int w,int h,Component message,Runnable action){super(x,y,w,h,message,b->action.run(),DEFAULT_NARRATION);}
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt){
            int fill=!active?DISABLED:isHoveredOrFocused()?HOVER:PANEL;
            int edge=active&&isHoveredOrFocused()?GOLD:BORDER;
            panel(g,getX(),getY(),getWidth(),getHeight(),4,fill,edge);
            var font=Minecraft.getInstance().font;
            String text=font.plainSubstrByWidth(getMessage().getString(),Math.max(0,getWidth()-8));
            g.drawCenteredString(font,text,getX()+getWidth()/2,getY()+(getHeight()-8)/2,!active?MUTED:isHoveredOrFocused()?GOLD:TEXT);
        }
    }
}
