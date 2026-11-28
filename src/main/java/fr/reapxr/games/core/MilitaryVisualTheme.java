package fr.reapxr.games.core;

import java.util.ArrayList;
import java.util.List;

/** Shared visual primitives in logical GUI pixels, independent of Minecraft rendering. */
public final class MilitaryVisualTheme {
    private MilitaryVisualTheme() {}
    public static final int BACKGROUND=0xF017191B, PANEL=0xFF24272B, BORDER=0xFF45484D,
        GOLD=0xFFFF373B, TEXT=0xFFF0EFEA, MUTED=0xFFB6BAC1, ERROR=0xFFED8989,
        HOVER=0xFF4A1A20, SELECTED=0xFF62131A, DISABLED=0xFF212326;
    public record Band(int x,int y,int width,int height) {}
    /** Non-overlapping scanline bands: no double blending of translucent corners. */
    public static List<Band> rounded(int width,int height,int requestedRadius) {
        if(width<0||height<0||requestedRadius<0)throw new IllegalArgumentException("negative geometry");
        if(width==0||height==0)return List.of();
        int r=Math.min(requestedRadius,Math.min(width,height)/2);
        if(r==0)return List.of(new Band(0,0,width,height));
        var bands=new ArrayList<Band>();
        for(int y=0;y<r;y++){
            double dy=r-y-.5;
            int inset=(int)Math.ceil(r-Math.sqrt(r*(double)r-dy*dy)-.5);
            bands.add(new Band(inset,y,width-2*inset,1));
        }
        if(height>2*r)bands.add(new Band(0,r,width,height-2*r));
        for(int y=r-1;y>=0;y--){var b=bands.get(y);bands.add(new Band(b.x(),height-1-y,b.width(),1));}
        return List.copyOf(bands);
    }
    public static int opacity(int color,double opacity) {
        if(!Double.isFinite(opacity)||opacity<0||opacity>1)throw new IllegalArgumentException("opacity");
        return ((int)Math.round((color>>>24)*opacity)<<24)|(color&0xFFFFFF);
    }
    public record Emblem(int tier,int bars,int stars,boolean master) {}
    /** Eleven grade families of five ranks; prestige emblems have a separate 1–10 identity. */
    public static Emblem emblem(MilitaryRank rank) {
        if(rank.prestige()==11)return new Emblem(0,0,0,true);
        if(rank.prestige()>0)return new Emblem(0,0,rank.prestige(),false);
        return new Emblem((rank.level()-1)/5+1,(rank.level()-1)%5+1,0,false);
    }
}
