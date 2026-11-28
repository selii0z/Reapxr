package fr.reapxr.games.core;

import java.io.*;
import java.nio.file.*;
import java.nio.channels.FileChannel;
import java.util.*;
import static fr.reapxr.games.core.GameCoordinator.Mode;

/** Local client preferences only. Anchors are normalized viewport coordinates. */
public final class HudProfiles {
    public enum Element { MINIMAP, SCORE, FEED, HEALTH, AMMO, STREAKS, NOTICES, TEAM, GAS, CASH, CONTRACT, WAVE, HITMARKER }
    public record Placement(double x,double y,int scale,int opacity,boolean visible) {
        public Placement {
            if(!Double.isFinite(x)||!Double.isFinite(y)||x<0||x>1||y<0||y>1||scale<50||scale>150||opacity<10||opacity>100)throw new IllegalArgumentException("Invalid HUD placement");
        }
        /** Clamp the rendered top-left so the widget stays inside the viewport. */
        public Pixel pixels(int viewportWidth,int viewportHeight,int baseWidth,int baseHeight){
            if(viewportWidth<1||viewportHeight<1||baseWidth<1||baseHeight<1)throw new IllegalArgumentException("Invalid dimensions");
            double effective=Math.min(scale/100.0,Math.min(viewportWidth/(double)baseWidth,viewportHeight/(double)baseHeight));
            int w=Math.max(1,(int)Math.floor(baseWidth*effective)),h=Math.max(1,(int)Math.floor(baseHeight*effective));
            return new Pixel((int)Math.round(x*(viewportWidth-w)),(int)Math.round(y*(viewportHeight-h)),w,h,opacity/100.0,visible);
        }
    }
    public record Pixel(int x,int y,int width,int height,double alpha,boolean visible){}
    private final EnumMap<Mode,EnumMap<Element,Placement>> profiles=new EnumMap<>(Mode.class);
    public HudProfiles(){for(Mode m:Mode.values())reset(m);}
    public static Set<Element> supported(Mode m){return Collections.unmodifiableSet(switch(m){
        case ZOMBIES->EnumSet.of(Element.HEALTH,Element.AMMO,Element.NOTICES,Element.TEAM,Element.CASH,Element.WAVE,Element.HITMARKER);
        case BATTLE_ROYALE->EnumSet.of(Element.MINIMAP,Element.SCORE,Element.FEED,Element.HEALTH,Element.AMMO,Element.NOTICES,Element.TEAM,Element.GAS,Element.CASH,Element.CONTRACT,Element.HITMARKER);
        case DOMINATION,MATCH_A_MORT->EnumSet.of(Element.MINIMAP,Element.SCORE,Element.FEED,Element.HEALTH,Element.AMMO,Element.STREAKS,Element.NOTICES,Element.TEAM,Element.HITMARKER);
    });}
    private static Placement initial(Element e){return switch(e){
        case MINIMAP->new Placement(.02,.02,100,90,true);case SCORE,WAVE->new Placement(.5,.02,100,90,true);
        case FEED->new Placement(.98,.04,100,90,true);case HEALTH->new Placement(.02,.98,100,100,true);
        case AMMO->new Placement(.98,.98,100,100,true);case STREAKS->new Placement(.5,.98,100,90,true);
        case NOTICES->new Placement(.5,.30,100,100,true);case TEAM->new Placement(.02,.62,100,90,true);
        case GAS->new Placement(.02,.27,100,90,true);case CASH->new Placement(.02,.84,100,90,true);
        case CONTRACT->new Placement(.98,.38,100,90,true);case HITMARKER->new Placement(.5,.5,100,100,true);
    };}
    public void reset(Mode mode){var map=new EnumMap<Element,Placement>(Element.class);for(Element e:supported(mode))map.put(e,initial(e));profiles.put(mode,map);}
    public Map<Element,Placement> view(Mode mode){return Map.copyOf(profiles.get(mode));}
    public void set(Mode mode,Element element,Placement placement){if(!supported(mode).contains(element))throw new IllegalArgumentException("Unsupported element");profiles.get(mode).put(element,Objects.requireNonNull(placement));}
    /** Strict schema: reject damaged files rather than silently overwrite preferences. */
    public static HudProfiles load(Path file)throws IOException{
        var out=new HudProfiles();if(!Files.exists(file,LinkOption.NOFOLLOW_LINKS))return out;
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>65536)throw new IOException("Invalid HUD file");
        var p=new Properties();try(var in=Files.newBufferedReader(file)){p.load(in);}catch(IllegalArgumentException ex){throw new IOException("Invalid HUD file",ex);}
        if(!"1".equals(p.remove("schema")))throw new IOException("Unknown HUD schema");
        try{for(String key:p.stringPropertyNames()){
            String[] k=key.split("\\.",-1),v=p.getProperty(key).split(",",-1);if(k.length!=2||v.length!=5||!Set.of("true","false").contains(v[4]))throw new IllegalArgumentException("Malformed HUD entry");
            out.set(Mode.valueOf(k[0]),Element.valueOf(k[1]),new Placement(Double.parseDouble(v[0]),Double.parseDouble(v[1]),Integer.parseInt(v[2]),Integer.parseInt(v[3]),Boolean.parseBoolean(v[4])));
        }}catch(IllegalArgumentException ex){throw new IOException("Invalid HUD entry",ex);}return out;
    }
    public void save(Path file)throws IOException{
        Path target=file.toAbsolutePath().normalize();Files.createDirectories(target.getParent());if(Files.isSymbolicLink(target))throw new IOException("Refuse symlink");
        var p=new Properties();p.setProperty("schema","1");for(Mode m:Mode.values())for(var e:view(m).entrySet()){var v=e.getValue();p.setProperty(m.name()+"."+e.getKey().name(),v.x+","+v.y+","+v.scale+","+v.opacity+","+v.visible);}
        Path tmp=Files.createTempFile(target.getParent(),"hud-",".tmp");try{try(var w=Files.newBufferedWriter(tmp)){p.store(w,"REAPXR HUD (local client)");}try(var c=FileChannel.open(tmp,StandardOpenOption.WRITE)){c.force(true);}Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(tmp);}
    }
}
