package fr.reapxr.games.core;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class PhysicalIntegrationTest {
    static int checks;
    static void check(boolean yes){checks++;if(!yes)throw new AssertionError("check "+checks);}
    interface Operation{void run()throws Exception;}
    static void fails(Operation x)throws Exception{try{x.run();throw new AssertionError("Expected failure");}catch(IOException|IllegalStateException expected){checks++;}}
    public static void main(String[] args)throws Exception{
        var root=Files.createTempDirectory("physical-kit");
        try{
            var store=new SurvivalSnapshotStore(root);var cat=ArmoryCatalog.base();var p=UUID.randomUUID();var s=UUID.randomUUID();var other=UUID.randomUUID();var kit=MatchLoadouts.starter(cat);
            class Fake implements PhysicalKitInstaller.Port<String>{boolean allowed=true,stageFail,replaceFail,match=true,revoke;int stages,writes;String live="survival";
                public boolean authorized(UUID a,UUID b){return allowed;}
                public String stage(MatchLoadouts.Kit k)throws IOException{stages++;if(stageFail)throw new IOException("stage");if(revoke)allowed=false;return k.name();}
                public void replace(UUID player,String st)throws IOException{writes++;live=st;if(replaceFail)throw new IOException("partial");}
                public boolean matches(UUID player,String st){return match&&live.equals(st);}}
            var f=new Fake();var i=new PhysicalKitInstaller<>(store,cat,f);
            fails(()->i.install(s,p,kit));check(f.stages==0&&f.writes==0);
            store.saveBeforeEntry(new SurvivalSnapshotStore.Snapshot(p,s,new byte[]{1,2,3}));
            fails(()->i.install(other,p,kit));check(f.stages==0);
            f.allowed=false;fails(()->i.install(s,p,kit));check(f.writes==0);f.allowed=true;
            f.stageFail=true;fails(()->i.install(s,p,kit));check(f.live.equals("survival")&&f.writes==0);f.stageFail=false;
            f.revoke=true;fails(()->i.install(s,p,kit));check(f.writes==0);f.revoke=false;f.allowed=true;
            var bad=new MatchLoadouts.Kit("bad",List.of(new MilitaryArmory.GunChoice("untrusted:gun",List.of())),Optional.empty(),Optional.empty(),Optional.empty(),Set.of(),false,false);
            fails(()->i.install(s,p,bad));check(f.writes==0);
            i.install(s,p,kit);check(f.writes==1&&f.live.equals(kit.name()));check(store.read(p).isPresent());
            f.match=false;fails(()->i.install(s,p,kit));check(store.read(p).isPresent()&&f.writes==2);f.match=true;
            f.replaceFail=true;fails(()->i.install(s,p,kit));check(store.read(p).isPresent()&&f.writes==3);f.replaceFail=false;
            store.acknowledgeRestored(p,s);fails(()->i.install(s,p,kit));check(f.writes==3);
            var gate=new ArenaIsolation("field:arena");var loc=new ArenaDefinition.Block(4,64,4);var outside=new ArenaDefinition.Block(100,64,100);
            var map=new ArenaDefinition("test",Set.of(MapRotation.Variant.BR),2,2,new ArenaDefinition.Bounds(new ArenaDefinition.Block(0,60,0),new ArenaDefinition.Block(10,70,10)),List.of(new ArenaDefinition.Block(1,64,1),new ArenaDefinition.Block(2,64,2)),Map.of(),Set.of(loc),Set.of(new ArenaDefinition.Block(5,64,5)),Set.of(new ArenaDefinition.Block(6,64,6)));
            gate.protect(p);check(!gate.allow(p,"minecraft:overworld",loc,ArenaProtection.Action.BREAK));check(gate.allow(other,"minecraft:overworld",loc,ArenaProtection.Action.BREAK));
            check(!gate.allow(p,"field:arena",loc,ArenaProtection.Action.CHEST));gate.mount(map,Set.of(p,other));check(!gate.allow(p,"field:arena",loc,ArenaProtection.Action.CHEST));gate.start();
            check(gate.allow(p,"field:arena",loc,ArenaProtection.Action.CHEST));check(!gate.allow(UUID.randomUUID(),"field:arena",loc,ArenaProtection.Action.CHEST));check(!gate.allow(p,"field:arena",outside,ArenaProtection.Action.CHEST));
            for(var action:ArenaProtection.Action.values())if(action!=ArenaProtection.Action.CHEST)check(!gate.allow(p,"field:arena",loc,action));
            check(!gate.allowWorldMutation("field:arena"));check(gate.allowWorldMutation("minecraft:overworld"));check(!gate.allowVanillaDamage(null,"minecraft:overworld",p,"minecraft:overworld"));check(!gate.allowVanillaDamage(other,"field:arena",UUID.randomUUID(),"minecraft:overworld"));check(gate.allowVanillaDamage(other,"minecraft:overworld",UUID.randomUUID(),"minecraft:overworld"));
            gate.restored(p);check(!gate.allow(p,"field:arena",loc,ArenaProtection.Action.CHEST));gate.protect(p);check(gate.allow(p,"field:arena",loc,ArenaProtection.Action.CHEST));
            fails(gate::unmount);gate.freeze();check(!gate.allow(p,"field:arena",loc,ArenaProtection.Action.CHEST));gate.unmount();check(!gate.allow(p,"minecraft:overworld",loc,ArenaProtection.Action.BREAK));gate.restored(p);check(gate.allow(p,"minecraft:overworld",loc,ArenaProtection.Action.BREAK));check(!gate.allow(p,"field:arena",loc,ArenaProtection.Action.CHEST));
        }finally{try(var paths=Files.walk(root)){for(var path:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(path);}}
        System.out.println("PASS: "+checks+" checks (staged physical kit, durable snapshot, failure recovery and arena isolation)");
    }
}
