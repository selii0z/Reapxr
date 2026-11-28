package fr.reapxr.games.core;

import java.util.*;

/** Four mode families, layout and safe initial selection, independent of native widgets. */
public final class MilitaryGamesHome {
    private MilitaryGamesHome() {}
    public enum Mode {
        ZOMBIES("Zombies", "Survivre aux vagues", MapRotation.Variant.ZOMBIES),
        ROYALE("Battle Royale", "Dernière escouade en vie", MapRotation.Variant.BR),
        DOMINATION("Domination", "Capturer les objectifs", MapRotation.Variant.DOMINATION),
        DEATHMATCH("Match à mort", "Éliminations et score", MapRotation.Variant.TEAM);
        private final String label,description;
        private final MapRotation.Variant preset;
        Mode(String label,String description,MapRotation.Variant preset){this.label=label;this.description=description;this.preset=preset;}
        public String label(){return label;}
        public String description(){return description;}
        public MapRotation.Variant preset(){return preset;}
        public MilitaryVisualAssets.Texture texture(){return MilitaryVisualAssets.mode(preset);}
        public boolean legacy(){return this==ZOMBIES;}
    }
    public record Rect(int x,int y,int width,int height){
        public Rect{if(x<0||y<0||width<0||height<0)throw new IllegalArgumentException("Geometry");}
        public boolean contains(Rect r){return r.x>=x&&r.y>=y&&(long)r.x+r.width<=(long)x+width&&(long)r.y+r.height<=(long)y+height;}
        public boolean overlaps(Rect r){return width>0&&height>0&&r.width>0&&r.height>0&&x<(long)r.x+r.width&&r.x<(long)x+width&&y<(long)r.y+r.height&&r.y<(long)y+height;}
    }
    public record Card(Mode mode,Rect bounds,Optional<Rect> image){}
    /** Small GUI sizes fall back to text cards; if even those cannot fit, use resize message. */
    public static List<Card> layout(int width,int height){
        if(width<120||height<104)return List.of();
        int columns=width>=240?2:1, rows=4/columns, gap=6;
        int totalWidth=Math.min(680,width-16), top=28, bottom=height-28;
        int w=(totalWidth-(columns-1)*gap)/columns, h=Math.min(105,(bottom-top-(rows-1)*gap)/rows);
        if(w<100||h<18)return List.of();
        int startX=(width-(columns*w+(columns-1)*gap))/2;
        int startY=top+(bottom-top-(rows*h+(rows-1)*gap))/2;
        var result=new ArrayList<Card>();
        for(var mode:Mode.values()){
            int i=mode.ordinal(), x=startX+(i%columns)*(w+gap), y=startY+(i/columns)*(h+gap);
            var box=new Rect(x,y,w,h);
            int maxW=w-8,maxH=h-23;
            int iw=Math.min(maxW,Math.max(0,maxH)*mode.texture().width()/mode.texture().height());
            int ih=iw*mode.texture().height()/mode.texture().width();
            Optional<Rect> art=ih>=12?Optional.of(new Rect(x+(w-iw)/2,y+3,iw,ih)):Optional.empty();
            result.add(new Card(mode,box,art));
        }
        return List.copyOf(result);
    }
    /** Never mutate a cached lobby, another leader's group or a running match. */
    public static Optional<GamesWire.Configure> initialSelection(Mode mode,long floor,long freshSequence,GamesLobby.View view){
        if(mode==null||mode.legacy()||view==null||freshSequence<=floor||!view.leader()||view.busy())return Optional.empty();
        var d=view.draft();
        // Keep custom settings and the selected sub-mode when already in the requested family.
        if(MilitaryVisualAssets.mode(d.settings().variant()).equals(mode.texture()))return Optional.empty();
        return Optional.of(new GamesWire.Configure(d.token(),d.revision(),GamesLobby.Settings.quick(mode.preset())));
    }
}
