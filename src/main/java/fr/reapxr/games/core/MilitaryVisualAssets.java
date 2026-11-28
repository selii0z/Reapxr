package fr.reapxr.games.core;

import java.util.*;

/** Strict, local texture registry. Network IDs never become arbitrary resource paths. */
public final class MilitaryVisualAssets {
    private MilitaryVisualAssets() {}
    public record Texture(String id,int width,int height) {
        public String path(){return "textures/gui/military/"+id+".png";}
        public String resource(){return "/assets/reapxr/"+path();}
    }
    private static final Map<String,Texture> ALL=build();
    private static Map<String,Texture> build(){
        var result=new LinkedHashMap<String,Texture>();
        for(String s:List.of("zombies","royale","domination","deathmatch"))add(result,"mode/"+s,840,200);
        for(int i=1;i<=55;i++)add(result,String.format(Locale.ROOT,"rank/grade_%02d",i),100,114);
        for(int i=1;i<=10;i++)add(result,String.format(Locale.ROOT,"rank/prestige_%02d",i),100,114);
        add(result,"rank/master",100,114);
        for(var c:MilitaryCosmetics.CATALOG){
            if(c.kind()==MilitaryCosmetics.Kind.CALLING_CARD)add(result,"card/"+c.id(),384,96);
            if(c.kind()==MilitaryCosmetics.Kind.OPERATOR)add(result,"operator/"+c.id(),96,96);
        }
        return Collections.unmodifiableMap(result);
    }
    private static void add(Map<String,Texture> m,String id,int w,int h){if(m.put(id,new Texture(id,w,h))!=null)throw new IllegalStateException("Duplicate texture");}
    public static Collection<Texture> all(){return ALL.values();}
    public static Optional<Texture> find(String id){return id==null?Optional.empty():Optional.ofNullable(ALL.get(id));}
    public static String validate(String id){if(id!=null&&!ALL.containsKey(id))throw new IllegalArgumentException("Unknown visual ID");return id;}
    public static Texture rank(MilitaryRank r){return ALL.get(r.prestige()==11?"rank/master":r.prestige()>0?String.format(Locale.ROOT,"rank/prestige_%02d",r.prestige()):String.format(Locale.ROOT,"rank/grade_%02d",r.level()));}
    public static Texture mode(MapRotation.Variant v){return ALL.get("mode/"+switch(v){case ZOMBIES->"zombies";case BR->"royale";case DOMINATION,GRANDE_DOMINATION->"domination";case TEAM,INDIVIDUAL->"deathmatch";});}
    public static Optional<Texture> portrait(String id){return id==null?Optional.empty():find("operator/"+id);}
    /** Local classic-arm skin path, derived only from a known operator; not a network GUI asset. */
    public static Optional<String> skinPath(String id){return portrait(id).map(t->"textures/entity/military/"+id+".png");}
    public static Optional<Texture> card(String id){return id==null?Optional.empty():find("card/"+id);}
}
