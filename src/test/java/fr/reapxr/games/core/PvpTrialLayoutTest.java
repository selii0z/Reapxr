package fr.reapxr.games.core;

import java.util.*;
import static fr.reapxr.games.core.ArenaDefinition.*;
import static fr.reapxr.games.core.MapRotation.Variant.*;
import static fr.reapxr.games.core.PvpTrialLayout.Cell.*;

public final class PvpTrialLayoutTest {
    private static int checks;
    private static void check(boolean ok){if(!ok)throw new AssertionError("check "+(checks+1));checks++;}
    private static void rejects(Runnable r){try{r.run();}catch(IllegalArgumentException ex){checks++;return;}throw new AssertionError("Expected rejection");}
    private static GamesLobby.Plan plan(MapRotation.Variant v,int count,int squad){
        var quick=GamesLobby.Settings.quick(v);
        var settings=new GamesLobby.Settings(v,GamesLobby.Preset.CUSTOM,count,squad,quick.difficulty(),true,quick.rules(),Set.of(),true,true,true);
        var humans=Set.of(new UUID(0,1));var arena=new ArrayList<ArenaMatch.Fighter>();var br=new ArrayList<RoyaleMatch.Fighter>();
        for(int i=0;i<count;i++){
            var id=new UUID(0,i+1);
            if(v==BR)br.add(new RoyaleMatch.Fighter(id,i/squad,i>0));
            else arena.add(new ArenaMatch.Fighter(id,settings.teamMatch()?(i<count/2?ArenaMatch.Side.BLUE:ArenaMatch.Side.RED):null,i>0));
        }
        return new GamesLobby.Plan(settings,humans,arena,br,false);
    }
    public static void main(String[] args){
        for(var map:PvpTrialMaps.definitions()){
            var layout=new PvpTrialLayout(map);var b=map.bounds();int loot=0,stations=0,markers=0,cover=0,crates=0;
            for(int x=b.min().x();x<=b.max().x();x++)for(int z=b.min().z();z<=b.max().z();z++)for(int y=b.min().y();y<=b.max().y();y++){
                var p=new Block(x,y,z);var c=layout.cell(p);
                if(y==b.min().y())check(c==FLOOR||c==OBJECTIVE);
                else if(x==b.min().x()||x==b.max().x()||z==b.min().z()||z==b.max().z())check(c==WALL);
                if(c==LOOT){check(map.chests().contains(p));loot++;}
                if(c==STATION){check(map.stations().contains(p));stations++;}
                if(c==OBJECTIVE)markers++;
                if(c==CRATE){check(!map.variants().contains(BR));crates++;}
                if(c==WALL&&x>b.min().x()&&x<b.max().x()&&z>b.min().z()&&z<b.max().z()){check(!map.variants().contains(BR));cover++;}
            }
            check(map.variants().contains(TEAM)?cover>0&&crates==48:map.variants().contains(DOMINATION)?cover==324&&crates==32:cover==0&&crates==0);
            check(loot==map.chests().size());check(stations==map.stations().size());check(markers==map.objectives().size()*49);
            for(var p:map.spawns()){check(layout.cell(p)==AIR);check(layout.cell(new Block(p.x(),p.y()+1,p.z()))==AIR);}
            rejects(()->layout.cell(new Block(b.min().x()-1,b.min().y(),b.min().z())));
            for(var v:map.variants()){
                int[] counts=v==BR?new int[]{16,32,60,64,100}:new int[]{2,12,32,v==DOMINATION?32:64};
                for(int count:counts)for(int squad:v==BR?new int[]{1,2,3,4}:new int[]{0}){
                    var p=plan(v,count,squad);var a=layout.assign(p);
                    check(a.size()==count);check(new HashSet<>(a.values()).size()==count);check(a.equals(layout.assign(p)));
                    check(a.values().stream().allMatch(map.spawns()::contains));
                    check(a.equals(layout.assign(new GamesLobby.Plan(p.settings(),p.humans(),p.arena(),p.royale(),false,map.id()))));
                    rejects(()->layout.assign(new GamesLobby.Plan(p.settings(),p.humans(),p.arena(),p.royale(),false,"wrong-map")));
                    if(p.settings().teamMatch()){
                        int blue=p.arena().stream().filter(f->f.side()==ArenaMatch.Side.BLUE).mapToInt(f->a.get(f.id()).x()).max().orElseThrow();
                        int red=p.arena().stream().filter(f->f.side()==ArenaMatch.Side.RED).mapToInt(f->a.get(f.id()).x()).min().orElseThrow();check(blue<red);
                    }
                    rejects(()->layout.assign(new GamesLobby.Plan(p.settings(),Set.of(UUID.randomUUID()),p.arena(),p.royale(),false)));
                }
            }
            if(!map.variants().contains(BR)) {
                // All standing cells and all 64 spawns must form one connected
                // walkable ground-level component without requiring jumping.
                var reachable=new HashSet<Block>();var queue=new ArrayDeque<Block>();
                var start=map.spawns().getFirst();reachable.add(start);queue.add(start);
                int[][] directions={{1,0},{-1,0},{0,1},{0,-1}};
                while(!queue.isEmpty()){
                    var at=queue.removeFirst();
                    for(var dir:directions){
                        var next=new Block(at.x()+dir[0],at.y(),at.z()+dir[1]);
                        if(b.contains(next)&&layout.cell(next)==AIR
                            &&layout.cell(new Block(next.x(),next.y()+1,next.z()))==AIR
                            &&reachable.add(next))queue.addLast(next);
                    }
                }
                check(reachable.containsAll(map.spawns()));
                int standing=0;
                for(int x=b.min().x()+1;x<b.max().x();x++)for(int z=b.min().z()+1;z<b.max().z();z++){
                    int y=start.y();
                    if(layout.cell(new Block(x,y,z))==AIR&&layout.cell(new Block(x,y+1,z))==AIR)standing++;
                }
                check(reachable.size()==standing&&standing>=3500);
                if(map.variants().contains(DOMINATION)){
                    for(var zone:map.objectives().values()){
                        var center=zone.center();
                        for(int dx=-zone.radius();dx<=zone.radius();dx++)
                            for(int dz=-zone.radius();dz<=zone.radius();dz++)
                                if(dx*dx+dz*dz<=zone.radius()*zone.radius()){
                                    var p=new Block(center.x()+dx,center.y(),center.z()+dz);
                                    check(reachable.contains(p));
                                }
                        for(var dest:DominationBotSites.standingSlots(zone,new UUID(0,0)))
                            check(reachable.contains(new Block((int)Math.floor(dest.x()),(int)dest.y(),(int)Math.floor(dest.z()))));
                    }
                    // Mirrored structural cover gives neither side an extra wall.
                    for(int x=1;x<63;x++)for(int z=1;z<63;z++)
                        check(layout.cell(new Block(b.min().x()+x,start.y(),z))==
                              layout.cell(new Block(b.min().x()+63-x,start.y(),z)));
                }
            }
            if(map.variants().contains(TEAM)){
                var start=map.spawns().getFirst();
                for(int x=26;x<=37;x++)for(int z=26;z<=37;z++)
                    check(layout.cell(new Block(b.min().x()+x,start.y(),b.min().z()+z))==AIR);
                check(layout.cell(new Block(b.min().x()+8,start.y()+1,b.min().z()+5))==WALL);
                check(layout.cell(new Block(b.min().x()+5,start.y()+1,b.min().z()+9))==AIR);
                var p=plan(TEAM,64,0);
                var unbalanced=p.arena().stream().map(f->new ArenaMatch.Fighter(f.id(),ArenaMatch.Side.BLUE,f.bot())).toList();
                rejects(()->layout.assign(new GamesLobby.Plan(p.settings(),p.humans(),unbalanced,List.of(),false)));
                var solo=plan(INDIVIDUAL,12,0);
                var distributed=layout.assign(solo).values();
                check(distributed.stream().mapToInt(Block::x).max().orElseThrow()-distributed.stream().mapToInt(Block::x).min().orElseThrow()>=42);
                check(distributed.stream().mapToInt(Block::z).max().orElseThrow()-distributed.stream().mapToInt(Block::z).min().orElseThrow()>=42);
                for(var a:distributed)for(var b2:distributed)if(!a.equals(b2))
                    check(Math.hypot(a.x()-b2.x(),a.z()-b2.z())>=14);
                var duel=layout.assign(plan(INDIVIDUAL,2,0)).values().stream().toList();
                check(Math.hypot(duel.get(0).x()-duel.get(1).x(),duel.get(0).z()-duel.get(1).z())>=60);
                var tagged=solo.arena().stream().map(f->new ArenaMatch.Fighter(f.id(),ArenaMatch.Side.RED,f.bot())).toList();
                rejects(()->layout.assign(new GamesLobby.Plan(solo.settings(),solo.humans(),tagged,List.of(),false)));
            }
            var other=map.variants().contains(BR)?TEAM:BR;
            rejects(()->layout.assign(plan(other,other==BR?16:12,other==BR?4:0)));
        }
        System.out.println("PvpTrialLayoutTest: "+checks+" checks passed");
    }
}
