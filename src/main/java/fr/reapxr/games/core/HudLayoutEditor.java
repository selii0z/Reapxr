package fr.reapxr.games.core;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import static fr.reapxr.games.core.HudProfiles.*;
import static fr.reapxr.games.core.GameCoordinator.Mode;

/** Local transactional editing, with the same normalized positioning as the live HUD. */
public final class HudLayoutEditor {
    public record Size(int width,int height){}
    private final HudProfiles live;
    private HudProfiles draft;
    private Mode mode;
    private Element selected;
    public HudLayoutEditor(HudProfiles live,Mode mode){this.live=Objects.requireNonNull(live);draft=copy(live);mode(mode);}
    private static HudProfiles copy(HudProfiles source){var out=new HudProfiles();transfer(source,out);return out;}
    private static void transfer(HudProfiles from,HudProfiles to){for(var m:Mode.values())from.view(m).forEach((e,p)->to.set(m,e,p));}
    public Mode mode(){return mode;}
    public void mode(Mode value){mode=Objects.requireNonNull(value);selected=HudProfiles.supported(mode).iterator().next();}
    public Element selected(){return selected;}
    public void select(Element value){if(!HudProfiles.supported(mode).contains(value))throw new IllegalArgumentException("Unsupported element");selected=value;}
    public Map<Element,Placement> view(){return draft.view(mode);}
    public Placement placement(){return view().get(selected);}
    public boolean dirty(){for(var m:Mode.values())if(!live.view(m).equals(draft.view(m)))return true;return false;}
    public void resetMode(){draft.reset(mode);}
    public void discard(){draft=copy(live);}
    public void save(Path path)throws IOException{draft.save(path);transfer(draft,live);}
    public void scale(int delta){var p=placement();update(p.x(),p.y(),clamp((long)p.scale()+delta,50,150),p.opacity(),p.visible());}
    public void opacity(int delta){var p=placement();update(p.x(),p.y(),p.scale(),clamp((long)p.opacity()+delta,10,100),p.visible());}
    public void toggle(){var p=placement();update(p.x(),p.y(),p.scale(),p.opacity(),!p.visible());}
    private static int clamp(long n,int min,int max){return (int)Math.max(min,Math.min(max,n));}
    private void update(double x,double y,int scale,int opacity,boolean visible){draft.set(mode,selected,new Placement(x,y,scale,opacity,visible));}
    /** Representative dimensions for dynamic widgets (team/feed can grow in actual play). */
    public static Size size(Element e){return switch(e){
        case MINIMAP->new Size(76,76);case SCORE->new Size(164,30);case FEED->new Size(178,41);
        case HEALTH->new Size(120,28);case AMMO->new Size(112,29);case STREAKS->new Size(155,28);
        case NOTICES->new Size(145,41);case TEAM->new Size(144,41);case GAS->new Size(120,29);
        case CASH->new Size(95,18);case CONTRACT->new Size(140,29);case WAVE->new Size(110,24);case HITMARKER->new Size(14,14);
    };}
    public static Size size(Mode mode,Element e){
        if(mode==Mode.ZOMBIES)return switch(e){
            case WAVE->new Size(144,30);case CASH->new Size(154,30);case NOTICES->new Size(155,85);case TEAM->new Size(180,41);default->size(e);
        };return size(e);
    }
    public Pixel pixel(Element e,int width,int height){var p=Objects.requireNonNull(view().get(e));var s=size(mode,e);return p.pixels(width,height,s.width(),s.height());}
    /** Move by desired top-left in preview coordinates, clamping to available travel. */
    public void move(double x,double y,int width,int height){if(!Double.isFinite(x)||!Double.isFinite(y))throw new IllegalArgumentException("Invalid pointer");var p=placement();var px=pixel(selected,width,height);update(normalize(x,width-px.width(),p.x()),normalize(y,height-px.height(),p.y()),p.scale(),p.opacity(),p.visible());}
    private static double normalize(double n,int span,double old){return span<=0?old:Math.max(0,Math.min(1,n/span));}
}
