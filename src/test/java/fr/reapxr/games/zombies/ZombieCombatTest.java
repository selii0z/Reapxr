package fr.reapxr.games.zombies;
import java.util.*;
import fr.reapxr.games.core.ArenaDefinition;
import static fr.reapxr.games.zombies.ZombieSpawnBridge.*;
import static fr.reapxr.games.zombies.ZombieCombat.*;
public final class ZombieCombatTest {
    static int checks;static void check(boolean b){if(!b)throw new AssertionError("check "+(checks+1));checks++;}
    static final UUID A=new UUID(0,1),B=new UUID(0,2),C=new UUID(0,3),OTHER=new UUID(0,4),SESSION=new UUID(0,5);
    static final Position ORIGIN=new Position(0,64,0);
    static class Fake implements ZombieSpawnBridge.Port,ZombieCombat.Port {
        final Map<Identity,ZombieRun.Spawn> zombies=new LinkedHashMap<>();final Map<UUID,Position> players=new HashMap<>();final Map<Identity,Optional<UUID>> targets=new HashMap<>();final List<UUID> hits=new ArrayList<>();int visuals;
        public boolean spawn(Identity id,ZombieRun.Spawn s){zombies.put(id,s);return true;}
        public Presence presence(Identity id){return zombies.containsKey(id)?Presence.LIVE:Presence.ABSENT;}
        public boolean remove(Identity id){zombies.remove(id);return true;}
        public Optional<Position> player(UUID id){return Optional.ofNullable(players.get(id));}
        public Optional<Position> zombie(Identity id){return zombies.containsKey(id)?Optional.of(ORIGIN):Optional.empty();}
        public void target(Identity id,Optional<UUID> t){targets.put(id,t);}
        public void visual(Position p){check(p.equals(ORIGIN));visuals++;}
        public void blast(UUID id,Position p,float d){check(d==4&&p.equals(ORIGIN));hits.add(id);}
    }
    static void physicalPowerPickup(){
        var run=new ZombieRun(List.of(A,B),0,false,12);
        var p=new Fake(){
            @Override public Optional<ZombiePowerEffects.Port> powerPort(){return Optional.of(new ZombiePowerEffects.Port(){
                public boolean refill(UUID id){check(id.equals(A)||id.equals(B));return true;}
                public boolean discard(UUID id,long token){return false;}
            });}
            @Override public boolean powerVisible(UUID id,Position origin){return id.equals(B);}
        };
        var bridge=new ZombieSpawnBridge(run,SESSION,"reapxr:arena",p);
        var bounds=new ArenaDefinition.Bounds(new ArenaDefinition.Block(-20,60,-20),new ArenaDefinition.Block(20,80,20));
        var c=new ZombieCombat(run,bridge,bounds,p);var effects=new ZombiePowerEffects(run,SESSION,"reapxr:arena");
        p.players.put(A,new Position(0,64,0));p.players.put(B,new Position(2,64,0));
        ZombieCommerce.Drop found=null;
        for(int w=1;w<=20&&found==null;w++){
            check(run.begin());
            while(run.fighting()){
                check(bridge.step());var id=p.zombies.keySet().stream().filter(x->bridge.identity(x.entity()).isPresent()).findFirst().orElseThrow();
                check(c.death(id,A,ORIGIN));
                if(run.fighting()&&!run.commerce().drops().isEmpty()){found=run.commerce().drops().getFirst();break;}
            }
            if(found==null){for(int i=0;i<400;i++)run.tick();}
        }
        check(found!=null);long id=found.id();
        c.tick(effects);check(run.commerce().drops().stream().anyMatch(d->d.id()==id)); // A behind wall, B too far
        p.players.put(B,new Position(1.5,64,0));run.presence(B,true,true);
        c.tick(effects);check(run.commerce().drops().stream().anyMatch(d->d.id()==id)); // safe shop
        run.presence(B,true,false);c.tick(effects);
        check(run.commerce().drops().stream().noneMatch(d->d.id()==id));
        c.tick(effects);check(run.commerce().drops().stream().noneMatch(d->d.id()==id));
        c.close();effects.close();check(bridge.close());
    }
    public static void main(String[] args){
        physicalPowerPickup();
        var run=new ZombieRun(List.of(A,B,C),0,false,12);var p=new Fake();var bridge=new ZombieSpawnBridge(run,SESSION,"reapxr:arena",p);
        var bounds=new ArenaDefinition.Bounds(new ArenaDefinition.Block(-20,60,-20),new ArenaDefinition.Block(20,80,20));var c=new ZombieCombat(run,bridge,bounds,p);
        p.players.put(A,new Position(3,64,0));p.players.put(B,new Position(1,64,0));p.players.put(C,new Position(21,64,0));p.players.put(OTHER,ORIGIN);
        check(run.begin());check(bridge.step());var id=p.zombies.keySet().iterator().next();check(c.choose(id).orElseThrow().equals(B));check(!c.mayTarget(id,OTHER));check(!c.mayTarget(id,C));
        run.presence(B,true,true);check(c.choose(id).orElseThrow().equals(A));run.presence(B,true,false);p.players.put(B,new Position(-3,64,0));check(c.choose(id).orElseThrow().equals(A));
        run.presence(A,false,false);check(c.choose(id).orElseThrow().equals(B));run.presence(A,true,false);p.players.put(B,new Position(4,64,0));
        check(!c.mayTarget(new Identity(UUID.randomUUID(),id.world(),id.entity(),id.token()),A));check(!c.mayTarget(new Identity(SESSION,id.world(),id.entity(),id.token()+1),A));c.tick();check(p.targets.get(id).orElseThrow().equals(A));
        check(blastRange(ORIGIN,new Position(3,64,0)));check(!blastRange(ORIGIN,new Position(3.01,64,0)));check(blastRange(ORIGIN,new Position(0,67,0)));check(!blastRange(ORIGIN,new Position(0,67.1,0)));
        int explosive=0;
        for(int w=1;w<=20;w++){
            while(run.fighting()){
                while(bridge.step()){}
                for(var entry:List.copyOf(p.zombies.entrySet())){
                    if(bridge.identity(entry.getKey().entity()).isEmpty())continue;
                    int before=p.visuals,hits=p.hits.size();boolean blast=entry.getValue().variant()==ZombieRules.Variant.EXPLOSIVE;
                    check(c.death(entry.getKey(),A,ORIGIN));check(!c.death(entry.getKey(),A,ORIGIN));c.tick();
                    if(blast&&run.fighting()){explosive++;check(p.visuals==before+1);check(p.hits.size()==hits+1);check(p.hits.getLast().equals(A));}
                    else{check(p.visuals==before);check(p.hits.size()==hits);}
                    c.tick();check(p.visuals==before+(blast&&run.fighting()?1:0));
                }
            }
            check(run.view(A).completed()==w);bridge.step();for(int i=0;i<100;i++)run.tick();if(w<20)check(run.begin());
        }
        check(explosive>0);check(!p.hits.contains(OTHER)&&!p.hits.contains(C)&&!p.hits.contains(B));c.close();check(!c.mayTarget(id,A));check(bridge.close());
        System.out.println("ZombieCombatTest: "+checks+" checks passed");
    }
}
