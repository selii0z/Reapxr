package fr.reapxr.games.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static fr.reapxr.games.core.ArenaDefinition.*;

/** Strict, bounded server configuration reader; this is not a world-format validator. */
public final class ArenaManifest {
    private ArenaManifest(){}
    private static final Set<String> KEYS=Set.of("id","variants","min","max","bounds.min","bounds.max","spawns","chests","stations","doors","objective.A","objective.B","objective.C","objective.D","objective.E");
    public static ArenaDefinition read(Path file)throws IOException{
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>262144)throw new IOException("Invalid manifest file");
        Map<String,String> p=new HashMap<>();
        try(var in=Files.newBufferedReader(file,StandardCharsets.UTF_8)){
            String line;while((line=in.readLine())!=null){line=line.strip();if(line.isEmpty()||line.startsWith("#"))continue;int i=line.indexOf('=');if(i<=0)throw new IOException("Expected key=value");String k=line.substring(0,i).strip(),v=line.substring(i+1).strip();if(!KEYS.contains(k)||p.putIfAbsent(k,v)!=null)throw new IOException("Unknown or duplicate key: "+k);}
        }
        try{
            EnumSet<MapRotation.Variant> variants=EnumSet.noneOf(MapRotation.Variant.class);for(String s:req(p,"variants").split(",",-1))if(!variants.add(MapRotation.Variant.valueOf(s.strip())))throw new IllegalArgumentException("Duplicate variant");
            Map<String,Zone> objectives=new HashMap<>();for(String n:List.of("A","B","C","D","E")){String v=p.get("objective."+n);if(v!=null){int[] a=ints(v,4);objectives.put(n,new Zone(new Block(a[0],a[1],a[2]),a[3]));}}
            return new ArenaDefinition(req(p,"id"),variants,Integer.parseInt(req(p,"min")),Integer.parseInt(req(p,"max")),new Bounds(block(req(p,"bounds.min")),block(req(p,"bounds.max"))),blocks(req(p,"spawns")),objectives,unique(p.getOrDefault("chests","")),unique(p.getOrDefault("stations","")),unique(p.getOrDefault("doors","")));
        }catch(IllegalArgumentException ex){throw new IOException("Invalid arena manifest: "+file.getFileName(),ex);}
    }
    private static String req(Map<String,String> p,String key){String v=p.get(key);if(v==null||v.isBlank())throw new IllegalArgumentException("Missing "+key);return v;}
    private static int[] ints(String s,int n){String[] a=s.split(",",-1);if(a.length!=n)throw new IllegalArgumentException("Wrong coordinate count");return Arrays.stream(a).map(String::strip).mapToInt(Integer::parseInt).toArray();}
    private static Block block(String s){int[] a=ints(s,3);return new Block(a[0],a[1],a[2]);}
    private static List<Block> blocks(String s){if(s.isBlank())return List.of();return Arrays.stream(s.split(";",-1)).map(ArenaManifest::block).toList();}
    private static Set<Block> unique(String s){var b=blocks(s);var set=new HashSet<>(b);if(set.size()!=b.size())throw new IllegalArgumentException("Duplicate location");return set;}
}
