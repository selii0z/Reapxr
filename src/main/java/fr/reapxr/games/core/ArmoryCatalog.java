package fr.reapxr.games.core;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
/** Allowlist derived from the bundled TaCZ base pack, never from arbitrary installed packs. */
public final class ArmoryCatalog {
    public record Accessory(String id,String slot) {}
    public record Weapon(String id,String type,int rank,Map<String,Integer> accessories) {
        public Weapon {accessories=Map.copyOf(accessories);}
        public boolean secondary(){return type.equals("pistol")||type.equals("rpg");}
    }
    private final Map<String,Weapon> guns;
    private final Map<String,Accessory> accessories;
    private ArmoryCatalog(Map<String,Weapon> guns,Map<String,Accessory> accessories){this.guns=Map.copyOf(guns);this.accessories=Map.copyOf(accessories);}
    public static ArmoryCatalog base() throws IOException {
        var attachments=new TreeMap<String,Accessory>();
        for(String[] r:rows("attachments.tsv",2)) {if(attachments.putIfAbsent(r[0],new Accessory(r[0],r[1]))!=null)throw new IOException("Duplicate attachment");}
        var weapons=new TreeMap<String,Weapon>();
        for(String[] r:rows("guns.tsv",4)) {
            var levels=new TreeMap<String,Integer>();String[] ids=r[3].isEmpty()?new String[0]:r[3].split(",");
            // Spread unlocks across levels 2–50; multiple unlocks may share a level.
            for(int i=0;i<ids.length;i++){if(!attachments.containsKey(ids[i]))throw new IOException("Unknown attachment");levels.put(ids[i],ids.length==1?2:2+48*i/(ids.length-1));}
            int rank=Integer.parseInt(r[2]);if(rank<1||rank>55||weapons.putIfAbsent(r[0],new Weapon(r[0],r[1],rank,levels))!=null)throw new IOException("Invalid weapon");
        }
        return new ArmoryCatalog(weapons,attachments);
    }
    private static List<String[]> rows(String name,int cols)throws IOException {
        var input=ArmoryCatalog.class.getResourceAsStream("/reapxr/"+name);if(input==null)throw new FileNotFoundException(name);
        try(var r=new BufferedReader(new InputStreamReader(input,StandardCharsets.UTF_8))){var out=new ArrayList<String[]>();for(String l;(l=r.readLine())!=null;){if(l.isBlank()||l.startsWith("#"))continue;var a=l.split("\t",-1);if(a.length!=cols)throw new IOException("Bad row: "+name);out.add(a);}return out;}
    }
    public Map<String,Weapon> weapons(){return guns;}
    public Map<String,Accessory> accessories(){return accessories;}
    public Weapon weapon(String id){var w=guns.get(id);if(w==null)throw new IllegalArgumentException("Weapon not in base catalogue: "+id);return w;}
    public Accessory accessory(String id){var a=accessories.get(id);if(a==null)throw new IllegalArgumentException("Unknown accessory: "+id);return a;}
    /** Candidate compatibility, not a substitute for the live TaCZ check. */
    public void validate(String weapon,Collection<String> ids,int level){
        if(level<1||level>50)throw new IllegalArgumentException("Weapon level");var w=weapon(weapon);var slots=new HashSet<String>();
        for(String id:ids){var a=accessory(id);var required=w.accessories().get(id);if(required==null||required>level||!slots.add(a.slot()))throw new IllegalArgumentException("Incompatible, locked or duplicate slot: "+id);}
    }
    public List<String> randomAttachments(String id,int count,Random rng){
        if(count<0)throw new IllegalArgumentException("Count");var candidates=new ArrayList<>(new TreeSet<>(weapon(id).accessories().keySet()));Collections.shuffle(candidates,rng);var slots=new HashSet<String>();var selected=new ArrayList<String>();
        for(String a:candidates){if(selected.size()>=count)break;if(slots.add(accessory(a).slot()))selected.add(a);}return List.copyOf(selected);
    }
}
