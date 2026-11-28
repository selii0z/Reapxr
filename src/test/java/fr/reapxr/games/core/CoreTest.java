package fr.reapxr.games.core;
import java.util.*;
import java.util.concurrent.*;
public final class CoreTest {
    static int checks;
    static void ok(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static void rejects(Runnable r){boolean caught=false;try{r.run();}catch(IllegalStateException|IllegalArgumentException ex){caught=true;}ok(caught);}
    public static void main(String[] args)throws Exception{
        UUID a=UUID.randomUUID(),b=UUID.randomUUID();
        var g=new GameCoordinator(); var s=g.reserve(GameCoordinator.Mode.ZOMBIES,Set.of(a));
        rejects(()->g.reserve(GameCoordinator.Mode.BATTLE_ROYALE,Set.of(b)));rejects(()->g.releaseAfterCleanup(s.id()));
        rejects(()->g.advance(s.id(),GameCoordinator.Phase.RUNNING));g.advance(s.id(),GameCoordinator.Phase.INTRO);g.advance(s.id(),GameCoordinator.Phase.RUNNING);g.advance(s.id(),GameCoordinator.Phase.FINISHING);g.advance(s.id(),GameCoordinator.Phase.CLEANUP);g.releaseAfterCleanup(s.id());ok(g.active().isEmpty());
        var next=g.reserve(GameCoordinator.Mode.DOMINATION,Set.of(b));rejects(()->g.releaseAfterCleanup(s.id()));g.advance(next.id(),GameCoordinator.Phase.RECOVERY);g.advance(next.id(),GameCoordinator.Phase.CLEANUP);g.releaseAfterCleanup(next.id());
        try(var ex=Executors.newFixedThreadPool(2)){var attempts=ex.invokeAll(List.<Callable<Boolean>>of(()->tryReserve(g,a),()->tryReserve(g,b)));ok(attempts.get(0).get()!=attempts.get(1).get());}
        var p=new PartyRegistry();var party=p.create(a);p.invite(a,b,0,20);rejects(()->p.accept(b,party.id(),20,4));p.invite(a,b,21,20);rejects(()->p.accept(b,party.id(),22,1));ok(p.accept(b,party.id(),22,4).members().size()==2);rejects(()->p.create(b));p.leave(a);ok(p.of(b).orElseThrow().leader().equals(b));
        var rot=new MapRotation();var v=MapRotation.Variant.TEAM;var arena1=new MapRotation.Arena("one",Set.of(v),2,12,true);var arena2=new MapRotation.Arena("two",Set.of(v),2,12,true);var unavailable=new MapRotation.Arena("three",Set.of(v),2,12,false);var list=List.of(arena1,arena2,unavailable);var rng=new Random(1);ok(rot.select(v,12,list,Set.of("one"),rng).equals(arena1));rot.markPlayed(v,arena1);ok(rot.select(v,12,list,Set.of("one"),rng).equals(arena2));rejects(()->rot.select(v,13,list,Set.of(),rng));ok(rot.select(v,12,List.of(arena1),Set.of(),rng).equals(arena1));
        var point=new DominationPoint();for(int i=0;i<100;i++)point.tick(1,0);double progress=point.state().progress();ok(Math.abs(progress-.5)<1e-8);for(int i=0;i<40;i++)point.tick(1,1);ok(point.state().contested()&&point.state().progress()==progress);for(int i=0;i<100;i++)point.tick(1,0);ok(point.state().owner()==DominationPoint.Team.BLUE);for(int i=0;i<59;i++)point.tick(0,4);ok(point.state().owner()==DominationPoint.Team.BLUE);point.tick(0,4);ok(point.state().owner()==DominationPoint.Team.RED);
        var curve=(java.util.function.IntToLongFunction)(x->100L);var rank=MilitaryRank.initial();ok(!rank.customClasses());rank=rank.addXp(300,curve);ok(rank.level()==4&&rank.customClasses());rank=rank.addXp(5100,curve);ok(rank.level()==55&&!rank.canPrestige(curve));rank=rank.addXp(100,curve);ok(rank.canPrestige(curve));for(int i=1;i<=11;i++){rank=rank.nextPrestige(curve);ok(rank.prestige()==i&&rank.level()==1);if(i<11)rank=rank.addXp(5500,curve);}ok(rank.unlocked(55));ok(rank.addXp(200000,curve).level()==1000);var master=rank;rejects(()->master.nextPrestige(curve));
        var k=new KillstreakTracker(Set.of(KillstreakTracker.Bonus.RECON),false);k.elimination(false);k.elimination(false);ok(k.elimination(true).isEmpty());ok(k.elimination(false).contains(KillstreakTracker.Bonus.RECON));k.death();ok(k.streak()==0&&k.available(KillstreakTracker.Bonus.RECON)==1);ok(k.consume(KillstreakTracker.Bonus.RECON));ok(!k.consume(KillstreakTracker.Bonus.RECON));for(int i=0;i<30;i++)k.elimination(false);ok(k.available(KillstreakTracker.Bonus.NUKE)==1);k.death();ok(k.available(KillstreakTracker.Bonus.NUKE)==0);
        var root=java.nio.file.Files.createTempDirectory("fo-snapshot-test");
        try {
            var store=new SurvivalSnapshotStore(root);var sid=UUID.randomUUID();var payload=new byte[]{1,2,3};store.saveBeforeEntry(new SurvivalSnapshotStore.Snapshot(a,sid,payload));
            var reopened=new SurvivalSnapshotStore(root);ok(reopened.pending().contains(a));ok(Arrays.equals(reopened.read(a).orElseThrow().payload(),payload));
            rejectsIo(()->reopened.saveBeforeEntry(new SurvivalSnapshotStore.Snapshot(a,UUID.randomUUID(),payload)));
            rejectsIo(()->reopened.acknowledgeRestored(a,UUID.randomUUID()));reopened.acknowledgeRestored(a,sid);reopened.acknowledgeRestored(a,sid);ok(reopened.read(a).isEmpty());
            rejectsIo(()->reopened.saveBeforeEntry(new SurvivalSnapshotStore.Snapshot(a,sid,payload)));
            var sid2=UUID.randomUUID();reopened.saveBeforeEntry(new SurvivalSnapshotStore.Snapshot(a,sid2,payload));var path=root.resolve("active").resolve(a+".bin");var bytes=java.nio.file.Files.readAllBytes(path);bytes[bytes.length-1]^=1;java.nio.file.Files.write(path,bytes);rejectsIo(()->reopened.read(a));
        } finally {try(var paths=java.nio.file.Files.walk(root)){for(var path:paths.sorted(Comparator.reverseOrder()).toList())java.nio.file.Files.deleteIfExists(path);}}
        System.out.println("PASS: "+checks+" checks (Java domain model only)");
    }
    interface IoAction { void run() throws java.io.IOException; }
    static void rejectsIo(IoAction r)throws Exception{boolean caught=false;try{r.run();}catch(java.io.IOException e){caught=true;}ok(caught);}
    static boolean tryReserve(GameCoordinator g,UUID p){try{g.reserve(GameCoordinator.Mode.MATCH_A_MORT,Set.of(p));return true;}catch(IllegalStateException e){return false;}}
}
