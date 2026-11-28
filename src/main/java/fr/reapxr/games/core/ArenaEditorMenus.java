package fr.reapxr.games.core;

import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;
import static fr.reapxr.games.core.ArenaDefinition.*;

/** Authenticated editor requests, processed on the server thread. Coordinates are explicit
 * draft coordinates, never a request to mutate a physical world. Publication requires the
 * editor's physical validator and an idle server. */
public final class ArenaEditorMenus {
    public enum Action { CATALOG, OPEN, STATUS, CONFIGURE, MARKER, OBJECTIVE, PUBLISH, DISCARD, MARKER_LIST }
    public record View(UUID token,long revision,String title,List<String> lines,List<String> issues){
        public View{if(revision<0)throw new IllegalArgumentException("Revision");Objects.requireNonNull(title);lines=List.copyOf(lines);issues=List.copyOf(issues);if(lines.size()>24||issues.size()>16)throw new IllegalArgumentException("View limit");}
    }
    private final ArenaEditor editor;
    private final Consumer<List<ArenaDefinition>> reload;
    public ArenaEditorMenus(ArenaEditor editor,Consumer<List<ArenaDefinition>> reload){this.editor=Objects.requireNonNull(editor);this.reload=Objects.requireNonNull(reload);}
    public void disconnect(UUID player){editor.disconnect(player);}
    private static String[] args(String input,int n){String[] a=input.isBlank()?new String[0]:input.strip().split("\\s+");if(a.length!=n)throw new IllegalArgumentException("Arguments");return a;}
    private static int number(String s){return Integer.parseInt(s);}
    private static Block block(String s){var a=s.split(",",-1);if(a.length!=3)throw new IllegalArgumentException("Coordinates");return new Block(number(a[0]),number(a[1]),number(a[2]));}
    private static String block(Block b){return b.x()+","+b.y()+","+b.z();}
    private static Set<MapRotation.Variant> variants(String s){var result=EnumSet.noneOf(MapRotation.Variant.class);for(String v:s.split(",",-1))if(!result.add(MapRotation.Variant.valueOf(v)))throw new IllegalArgumentException("Duplicate mode");return result;}
    private View draft(UUID player,ArenaEditor.Draft d){var lines=new ArrayList<String>();lines.add("Modes : "+String.join(", ",d.variants().stream().map(Enum::name).sorted().toList()));lines.add("Combattants : "+d.min()+" à "+d.max());lines.add(d.bounds()==null?"Limites : non définies":"Limites : "+block(d.bounds().min())+" / "+block(d.bounds().max()));lines.add("Spawns : "+d.spawns().size()+" | Coffres : "+d.chests().size());lines.add("Stations : "+d.stations().size()+" | Portes : "+d.doors().size());for(var e:new TreeMap<>(d.objectives()).entrySet())lines.add("Objectif "+e.getKey()+" : "+block(e.getValue().center())+" (r="+e.getValue().radius()+")");return new View(d.token(),d.revision(),"Carte : "+d.id(),lines,editor.issues(player,d.token(),d.revision()));}
    private View catalog(UUID player,int page)throws IOException{var all=editor.catalog(player);if(page<0||page>Math.max(0,(all.size()-1)/20))throw new IllegalArgumentException("Page");int start=page*20;var lines=new ArrayList<String>();lines.add("Page "+(page+1)+" / "+Math.max(1,(all.size()+19)/20));for(var d:all.subList(start,Math.min(start+20,all.size())))lines.add(d.id()+" · "+d.min()+"–"+d.max()+" combattants");return new View(null,0,"Cartes publiées",lines,List.of());}
    public View handle(UUID player,GamesWire.EditorRequest r)throws IOException{
        var current=editor.current(player); // permission checked for every request, even reads
        var input=r.arguments();if(input==null||input.length()>512)throw new IllegalArgumentException("Arguments limit");
        if(r.action()==Action.CATALOG){if(current.isPresent())return draft(player,current.get());return catalog(player,number(args(input,1)[0]));}
        if(r.action()==Action.STATUS){args(input,0);return current.isPresent()?draft(player,current.get()):catalog(player,0);}
        if(r.action()==Action.OPEN){var a=args(input,1);return draft(player,editor.open(player,a[0]));}
        var d=current.orElseThrow(()->new IllegalStateException("No draft"));if(!d.token().equals(r.token())||d.revision()!=r.revision())throw new IllegalStateException("Stale draft");
        return switch(r.action()){
            case CONFIGURE->{var a=args(input,5);yield draft(player,editor.configure(player,d.token(),d.revision(),variants(a[0]),number(a[1]),number(a[2]),new Bounds(block(a[3]),block(a[4]))));}
            case MARKER_LIST->{var a=args(input,2);var kind=ArenaEditor.Marker.valueOf(a[0]);int page=number(a[1]);Collection<Block> markers=switch(kind){case SPAWN->d.spawns();case CHEST->d.chests();case STATION->d.stations();case DOOR->d.doors();};var sorted=markers.stream().sorted(Comparator.comparingInt(Block::x).thenComparingInt(Block::y).thenComparingInt(Block::z)).toList();if(page<0||page>Math.max(0,(sorted.size()-1)/20))throw new IllegalArgumentException("Page");int start=page*20;var lines=new ArrayList<String>();lines.add(kind+" · page "+(page+1)+" / "+Math.max(1,(sorted.size()+19)/20));for(var marker:sorted.subList(start,Math.min(start+20,sorted.size())))lines.add(block(marker));yield new View(d.token(),d.revision(),"Marqueurs : "+d.id(),lines,editor.issues(player,d.token(),d.revision()));}
            case MARKER->{var a=args(input,3);if(!a[0].equals("+")&&!a[0].equals("-"))throw new IllegalArgumentException("Marker operation");yield draft(player,editor.marker(player,d.token(),d.revision(),ArenaEditor.Marker.valueOf(a[1]),block(a[2]),a[0].equals("+")));}
            case OBJECTIVE->{var a=input.strip().split("\\s+");if(a.length==2&&a[0].equals("-"))yield draft(player,editor.objective(player,d.token(),d.revision(),a[1],null));if(a.length!=4||!a[0].equals("+"))throw new IllegalArgumentException("Objective operation");yield draft(player,editor.objective(player,d.token(),d.revision(),a[1],new Zone(block(a[2]),number(a[3]))));}
            case PUBLISH->{args(input,0);var all=new TreeMap<String,ArenaDefinition>();for(var def:editor.catalog(player))all.put(def.id(),def);var def=editor.publish(player,d.token(),d.revision());all.put(def.id(),def);reload.accept(List.copyOf(all.values()));yield new View(null,0,"Carte publiée : "+def.id(),List.of("Catalogue actualisé"),List.of());}
            case DISCARD->{args(input,0);editor.discard(player,d.token(),d.revision());yield catalog(player,0);}
            default->throw new IllegalArgumentException("Action");
        };
    }
}
