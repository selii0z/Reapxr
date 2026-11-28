package fr.reapxr.games.zombies;
import java.util.*;
import static fr.reapxr.games.zombies.ZombieSpawnBridge.*;
public final class ZombieSpawnBridgeTest {
    static int checks;static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static final UUID PLAYER=new UUID(0,1),SESSION=new UUID(0,2);static final String WORLD="reapxr:arena";
    static final class Fake implements Port {
        final Map<Identity,ZombieRun.Spawn> entities=new LinkedHashMap<>();boolean failSpawn,failRemove,unknown;int attempts;
        public boolean spawn(Identity id,ZombieRun.Spawn req){attempts++;entities.put(id,req);return !failSpawn;}
        public Presence presence(Identity id){return unknown?Presence.UNKNOWN:entities.containsKey(id)?Presence.LIVE:Presence.ABSENT;}
        public boolean remove(Identity id){if(failRemove)return false;entities.remove(id);return true;}
    }
    public static void main(String[] args){
        var run=new ZombieRun(List.of(PLAYER),0,false,42);var p=new Fake();var bridge=new ZombieSpawnBridge(run,SESSION,WORLD,p);
        check(!bridge.step());check(run.begin());p.failSpawn=true;p.failRemove=true;check(!bridge.step());check(p.entities.size()==1);int attempts=p.attempts;check(!bridge.step());check(p.attempts==attempts);
        p.failSpawn=false;p.failRemove=false;check(bridge.step());check(p.entities.size()==1);var id=p.entities.keySet().iterator().next();check(bridge.identity(id.entity()).orElseThrow().equals(id));
        check(!bridge.death(new Identity(UUID.randomUUID(),WORLD,id.entity(),id.token()),PLAYER));check(!bridge.death(new Identity(SESSION,"wrong",id.entity(),id.token()),PLAYER));check(!bridge.death(new Identity(SESSION,WORLD,id.entity(),id.token()+1),PLAYER));
        p.unknown=true;check(!bridge.step()); // unconfirmed creation cannot be accepted while presence is unknown
        check(bridge.identity(id.entity()).isPresent());p.unknown=false;check(bridge.step());
        p.entities.remove(id);check(bridge.step());check(bridge.identity(id.entity()).isEmpty());check(!bridge.death(id,PLAYER));
        while(bridge.step()){}check(p.entities.size()==5);long points=run.balance(PLAYER);
        for(var e:List.copyOf(p.entities.keySet())){check(bridge.death(e,PLAYER));check(!bridge.death(e,PLAYER));check(bridge.identity(e.entity()).isEmpty());}
        check(run.view(PLAYER).completed()==1);check(run.balance(PLAYER)==points+500);p.failRemove=true;check(!bridge.close());check(!bridge.step());p.failRemove=false;check(bridge.close());check(p.entities.isEmpty());check(bridge.close());
        // Every variant and its original spawn index survive an accidental disappearance.
        run=new ZombieRun(List.of(PLAYER),0,false,12);p=new Fake();bridge=new ZombieSpawnBridge(run,SESSION,WORLD,p);check(run.begin());Set<ZombieRules.Variant> variants=EnumSet.noneOf(ZombieRules.Variant.class);
        for(int wave=1;wave<=20;wave++){
            check(bridge.step());var old=p.entities.entrySet().iterator().next();var oldId=old.getKey();var spawn=old.getValue();p.entities.remove(oldId);check(bridge.step());var replacement=p.entities.entrySet().iterator().next();check(replacement.getValue().variant()==spawn.variant());check(replacement.getValue().index()==spawn.index());check(replacement.getKey().token()!=oldId.token());
            while(run.view(PLAYER).phase()==ZombieRun.Phase.FIGHT){while(bridge.step()){}for(var e:List.copyOf(p.entities.entrySet())){if(bridge.identity(e.getKey().entity()).isPresent()){variants.add(e.getValue().variant());check(bridge.death(e.getKey(),PLAYER));}}}
            check(run.view(PLAYER).completed()==wave);bridge.step();check(p.entities.isEmpty());for(int i=0;i<100;i++)run.tick();if(wave<20)check(run.begin());
        }
        check(variants.size()==6);check(bridge.close());System.out.println("ZombieSpawnBridgeTest: "+checks+" checks passed");
    }
}
