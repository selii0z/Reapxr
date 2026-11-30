package fr.reapxr.games.core;

import java.util.*;
import static fr.reapxr.games.core.ArenaDefinition.*;

/** Deterministic terrain and starting positions for the disposable PvP test maps only. */
public final class PvpTrialLayout {
    public enum Cell { AIR, FLOOR, WALL, OBJECTIVE, LOOT, STATION, CRATE }
    private final ArenaDefinition map;
    private final Set<Block> objectives;

    public PvpTrialLayout(ArenaDefinition map) {
        this.map = Objects.requireNonNull(map);
        if (!PvpTrialMaps.definitions().contains(map)) throw new IllegalArgumentException("Not a trial map");
        var markers = new HashSet<Block>();
        for (var zone : map.objectives().values()) {
            var p = zone.center();
            for (int dx=-zone.radius(); dx<=zone.radius(); dx++)
                for (int dz=-zone.radius(); dz<=zone.radius(); dz++)
                    if (dx*dx+dz*dz<=zone.radius()*zone.radius()) markers.add(new Block(p.x()+dx,p.y()-1,p.z()+dz));
        }
        objectives = Set.copyOf(markers);
        for (var p : map.spawns()) {
            var floor = cell(new Block(p.x(),p.y()-1,p.z()));
            if ((floor!=Cell.FLOOR&&floor!=Cell.OBJECTIVE)||cell(p)!=Cell.AIR||cell(new Block(p.x(),p.y()+1,p.z()))!=Cell.AIR)
                throw new IllegalArgumentException("Obstructed trial spawn");
        }
    }
    public ArenaDefinition map() { return map; }
    public Cell cell(Block p) {
        if (!map.bounds().contains(p)) throw new IllegalArgumentException("Outside trial map");
        var min=map.bounds().min(); var max=map.bounds().max();
        if (p.y()==min.y()) return objectives.contains(p)?Cell.OBJECTIVE:Cell.FLOOR;
        if (p.x()==min.x()||p.x()==max.x()||p.z()==min.z()||p.z()==max.z()) return Cell.WALL;
        if (map.chests().contains(p)) return Cell.LOOT;
        if (map.stations().contains(p)) return Cell.STATION;
        // Domination: mirrored cover bands and four crate stacks outside the five
        // objective circles. Three routes across each band stay open.
        if(map.variants().contains(MapRotation.Variant.DOMINATION)){
            int x=p.x()-min.x(),z=p.z()-min.z(),h=p.y()-min.y();
            if(h<=3&&(x==22||x==41)&&((z>=8&&z<=19)||(z>=23&&z<=26)||(z>=38&&z<=41)||(z>=45&&z<=56)))
                return Cell.WALL;
            if(h<=3&&(z==22||z==41)&&((x>=7&&x<=17)||(x>=46&&x<=56)))
                return Cell.WALL;
            if(h<=2&&(stack(x,z,15,23)||stack(x,z,47,23)||stack(x,z,15,37)||stack(x,z,47,37)))
                return Cell.CRATE;
        }
        // Mixed industrial training arena: interrupted walls, cross routes, central
        // courtyard and crate stacks. Preserve the existing spawn grid and fixture lane.
        if(map.variants().contains(MapRotation.Variant.TEAM)){
            int x=p.x()-min.x(),z=p.z()-min.z(),h=p.y()-min.y();
            if(x>=26&&x<=37&&z>=26&&z<=37)return Cell.AIR;
            if(h<=3&&x>=8&&x<=50&&(x-8)%7==0&&z>=3&&z<=56&&(z-3)%7<5){
                int column=(x-8)/7,row=(z-3)/7;
                if((column+row)%3!=2)return Cell.WALL;
            }
            if(h<=3&&z>=15&&z<=50&&(z-8)%7==0&&x>=10&&x<=56&&(x-3)%7<4){
                int row=(z-8)/7,column=(x-3)/7;
                if((column+2*row)%3==1)return Cell.WALL;
            }
            if(h<=2&&(stack(x,z,24,24)||stack(x,z,38,24)||stack(x,z,24,38)
                    ||stack(x,z,38,38)||stack(x,z,10,39)||stack(x,z,51,24)))return Cell.CRATE;
        }
        return Cell.AIR;
    }
    private static boolean stack(int x,int z,int a,int b){return x>=a&&x<a+2&&z>=b&&z<b+2;}
    /** All positions are chosen server-side from the authenticated lobby plan. */
    public Map<UUID,Block> assign(GamesLobby.Plan plan) {
        Objects.requireNonNull(plan);
        var settings=plan.settings(); int count=settings.fighters();
        if (plan.mapId()!=null&&!map.id().equals(plan.mapId())) throw new IllegalArgumentException("Wrong selected trial map");
        if (!map.variants().contains(settings.variant())||count<map.min()||count>map.max()) throw new IllegalArgumentException("Incompatible trial map");
        var result=new LinkedHashMap<UUID,Block>(); var humans=new HashSet<UUID>();
        var slots=new ArrayList<>(map.spawns());
        if (settings.variant()==MapRotation.Variant.BR) {
            if (!plan.arena().isEmpty()||plan.royale().size()!=count) throw new IllegalArgumentException("Invalid BR roster");
            if (settings.squadSize()<1||settings.squadSize()>4) throw new IllegalArgumentException("Invalid squad size");
            var squads=new TreeMap<Integer,List<RoyaleMatch.Fighter>>();
            for (var f:plan.royale()) {squads.computeIfAbsent(f.team(),k->new ArrayList<>()).add(f);if(!f.bot())humans.add(f.id());}
            if (squads.values().stream().anyMatch(squad->squad.size()>settings.squadSize())) throw new IllegalArgumentException("Squad capacity");
            for (var squad:squads.values()) {
                squad.sort(Comparator.comparing(RoyaleMatch.Fighter::id));
                var anchor=slots.getFirst();
                slots.sort(Comparator.comparingLong(p->distance(p,anchor)));
                for (var fighter:squad) put(result,fighter.id(),slots.removeFirst());
            }
        } else {
            if (!plan.royale().isEmpty()||plan.arena().size()!=count) throw new IllegalArgumentException("Invalid PvP roster");
            if (settings.squadSize()!=0) throw new IllegalArgumentException("Invalid arena squad size");
            if (settings.teamMatch()) {
                long blues=plan.arena().stream().filter(f->f.side()==ArenaMatch.Side.BLUE).count();
                long reds=plan.arena().stream().filter(f->f.side()==ArenaMatch.Side.RED).count();
                if (count%2!=0||blues!=count/2||reds!=count/2) throw new IllegalArgumentException("Unbalanced teams");
            } else if (plan.arena().stream().anyMatch(f->f.side()!=null)) throw new IllegalArgumentException("Unexpected team");
            slots.sort(Comparator.comparingInt(Block::x).thenComparingInt(Block::z));
            int blue=0,red=0;
            for(var f:plan.arena()) {
                if(!f.bot())humans.add(f.id());
                if(settings.teamMatch()) {
                    if(f.side()==null)throw new IllegalArgumentException("Missing team");
                    if(f.side()==ArenaMatch.Side.BLUE)put(result,f.id(),slots.get(blue++));
                    else put(result,f.id(),slots.get(slots.size()-1-red++));
                } else {
                    // FFA starts should cover the arena, not the first two spawn columns.
                    var next=result.isEmpty()?slots.getFirst():slots.stream().max(Comparator
                        .comparingLong((Block p)->result.values().stream().mapToLong(q->distance(p,q)).min().orElse(0))
                        .thenComparingInt(Block::x).thenComparingInt(Block::z)).orElseThrow();
                    put(result,f.id(),next);slots.remove(next);
                }
            }
            if(settings.teamMatch()&&(blue!=count/2||red!=count/2))throw new IllegalArgumentException("Unbalanced teams");
        }
        if(result.size()!=count||new HashSet<>(result.values()).size()!=count||humans.isEmpty()||!humans.equals(plan.humans())) throw new IllegalArgumentException("Invalid roster");
        return Collections.unmodifiableMap(result);
    }
    private static void put(Map<UUID,Block> out,UUID id,Block p) {
        if(out.putIfAbsent(id,p)!=null)throw new IllegalArgumentException("Duplicate fighter");
    }
    private static long distance(Block a,Block b) {
        long dx=(long)a.x()-b.x(),dz=(long)a.z()-b.z();return dx*dx+dz*dz;
    }
}
