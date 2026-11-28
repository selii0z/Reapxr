package fr.reapxr.games.core;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static fr.reapxr.games.core.MilitaryCombatEvents.*;
import static fr.reapxr.games.core.MilitaryChallenges.Mode;
import static fr.reapxr.games.core.GameCoordinator.Phase;
public final class ServerIntegrationTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    interface Attempt{void run()throws Exception;}
    static void rejects(Class<? extends Throwable> kind,Attempt a)throws Exception{checks++;try{a.run();}catch(Throwable e){if(kind.isInstance(e))return;throw new AssertionError(e);}throw new AssertionError("Missing rejection");}
    static final LocalDate DATE=LocalDate.of(2026,11,26);
    static final String WORLD="reapxr:military", GUN="tacz:m4a1";
    static class FakeWorld implements ServerMatchLifecycle.WorldPort {
        final Map<UUID,byte[]> inv=new HashMap<>();final Set<UUID> offline=new HashSet<>();final Set<UUID> entered=new HashSet<>();final SurvivalSnapshotStore store;boolean legacy,failEnter,failRestore,failCleanup;int prepares,cleans,orphans;
        FakeWorld(SurvivalSnapshotStore store){this.store=store;}
        public boolean legacyGameActive(){return legacy;}
        public byte[] capture(UUID p)throws IOException{if(offline.contains(p))throw new IOException("Offline");return inv.get(p).clone();}
        public void prepare(GameCoordinator.Session s)throws IOException{prepares++;for(UUID p:s.players())check(store.read(p).orElseThrow().session().equals(s.id()));}
        public void enter(UUID p,UUID session)throws IOException{entered.add(p);inv.put(p,new byte[]{9});if(failEnter)throw new IOException("Enter failed after mutation");}
        public boolean restoreAndPersist(UUID p,byte[] snapshot)throws IOException{if(failRestore)throw new IOException("Write failure");if(offline.contains(p))return false;inv.put(p,snapshot.clone());entered.remove(p);return true;}
        public void cleanup(UUID session)throws IOException{if(failCleanup)throw new IOException("Cleanup failed");cleans++;}
        public void cleanupOrphans(){orphans++;}
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("fo-server-adapter");try{
            UUID a=UUID.randomUUID(),b=UUID.randomUUID(),c=UUID.randomUUID(),other=UUID.randomUUID();var snapshots=new SurvivalSnapshotStore(dir.resolve("survival"));var world=new FakeWorld(snapshots);world.inv.put(a,new byte[]{1,2});world.inv.put(b,new byte[]{3});var life=new ServerMatchLifecycle(snapshots,world);
            check(!life.canStartLegacy());rejects(IllegalStateException.class,()->life.prepare(GameCoordinator.Mode.DOMINATION,Set.of(a)));life.recoverBoot();check(world.orphans==1&&life.canStartLegacy());world.legacy=true;rejects(IllegalStateException.class,()->life.prepare(GameCoordinator.Mode.DOMINATION,Set.of(a)));world.legacy=false;
            var s=life.prepare(GameCoordinator.Mode.DOMINATION,Set.of(a,b));check(s.phase()==Phase.INTRO);check(!life.canStartLegacy()&&world.entered.size()==2);check(!life.recoverLogin(a));rejects(IllegalStateException.class,()->life.prepare(GameCoordinator.Mode.BATTLE_ROYALE,Set.of(a)));life.start(s.id());check(life.active().orElseThrow().phase()==Phase.RUNNING);world.offline.add(b);life.finish(s.id());check(life.active().isEmpty()&&life.canStartLegacy());check(Arrays.equals(world.inv.get(a),new byte[]{1,2}));check(snapshots.read(b).isPresent());check(!life.canStartLegacy(Set.of(b))&&life.canStartLegacy(Set.of(a)));rejects(IOException.class,()->life.prepare(GameCoordinator.Mode.MATCH_A_MORT,Set.of(b)));world.offline.clear();check(life.recoverLogin(b)&&snapshots.read(b).isEmpty());check(Arrays.equals(world.inv.get(b),new byte[]{3}));
            world.failEnter=true;rejects(IOException.class,()->life.prepare(GameCoordinator.Mode.MATCH_A_MORT,Set.of(a,b)));check(life.active().isEmpty()&&snapshots.pending().isEmpty());check(Arrays.equals(world.inv.get(a),new byte[]{1,2})&&Arrays.equals(world.inv.get(b),new byte[]{3}));world.failEnter=false;
            var fail=life.prepare(GameCoordinator.Mode.MATCH_A_MORT,Set.of(a));life.start(fail.id());world.failRestore=true;rejects(IOException.class,()->life.finish(fail.id()));check(life.active().orElseThrow().phase()==Phase.CLEANUP);check(!life.canStartLegacy()&&snapshots.read(a).isPresent());world.failRestore=false;world.failCleanup=true;rejects(IOException.class,()->life.cleanup(fail.id()));check(!life.canStartLegacy()&&snapshots.read(a).isEmpty());world.failCleanup=false;life.cleanup(fail.id());check(life.canStartLegacy());
            var crashed=life.prepare(GameCoordinator.Mode.DOMINATION,Set.of(a));life.start(crashed.id());var restarted=new ServerMatchLifecycle(snapshots,world);restarted.recoverBoot();check(restarted.canStartLegacy()&&snapshots.pending().isEmpty());check(Arrays.equals(world.inv.get(a),new byte[]{1,2}));
            try(var store=new MilitaryProfileStore(dir.resolve("profiles"))){
                var cat=ArmoryCatalog.base();var service=new MilitaryProgressService(store,cat,n->100000,WeaponProgress::proposedCurve);var mid=UUID.randomUUID();long match=store.allocateMatch();service.loadOrCreate(a,DATE,42);service.start(a,match,mid,Mode.DEATHMATCH,"rust",true,DATE);
                var arena=new ArenaMatch(ArenaMatch.Rules.standard(ArenaMatch.Variant.TEAM),List.of(new ArenaMatch.Fighter(a,ArenaMatch.Side.BLUE,false),new ArenaMatch.Fighter(b,ArenaMatch.Side.BLUE,true),new ArenaMatch.Fighter(c,ArenaMatch.Side.RED,true)));arena.start();
                var ev=new MilitaryCombatEvents(match,mid,Mode.DEATHMATCH,false,BotDifficulty.NORMAL,cat,service,List.of(new Fighter(a,false,0,Set.of(),false),new Fighter(b,true,0,Set.of(),false),new Fighter(c,true,1,Set.of(),false)));var bridge=new ArenaCombatBridge(arena,ev);var notices=new ArrayList<Notice>();
                var port=new GunEventRouter.Port(){public boolean running(){return arena.status()==ArenaMatch.Status.RUNNING;}public boolean alive(UUID p){return arena.scores().stream().anyMatch(x->x.fighter().id().equals(p)&&x.health()>0&&x.present());}public Gun gunForHit(UUID p,String id){return new Gun(id,false,true,false);}public boolean defending(UUID p,UUID v){return false;}public void notices(List<Notice> n){notices.addAll(n);}};
                var router=new GunEventRouter(Set.of(a,b,c),WORLD,port,cat,bridge,null);
                check(!router.intercept(other,"minecraft:overworld",UUID.randomUUID(),"minecraft:overworld"));check(router.intercept(other,"minecraft:overworld",a,WORLD));check(router.intercept(null,null,c,WORLD));check(router.intercept(other,WORLD,null,WORLD));check(!router.shot(other,WORLD,GUN,DATE));check(!router.shot(a,"minecraft:overworld",GUN,DATE));check(!router.shot(a,WORLD,"other:gun",DATE));check(router.shot(a,WORLD,GUN,DATE));
                UUID bullet=UUID.randomUUID();check(router.hit(bullet,a,WORLD,b,WORLD,GUN,40,false,1,DATE)==0);check(router.hit(bullet,other,WORLD,c,WORLD,GUN,40,false,1,DATE)==0);check(router.hit(bullet,a,WORLD,c,"minecraft:overworld",GUN,40,false,1,DATE)==0);check(router.hit(bullet,a,WORLD,c,WORLD,GUN,40,false,1,DATE)==40);check(router.hit(bullet,a,WORLD,c,WORLD,GUN,40,false,1,DATE)==0);check(router.hit(UUID.randomUUID(),a,WORLD,c,WORLD,GUN,60,true,2,DATE)==60);check(ev.counts(a).kills()==1);check(ev.counts(a).get(MilitaryStatistics.Metric.SHOTS)==1);check(ev.counts(a).get(MilitaryStatistics.Metric.DAMAGE)==100);check(ev.counts(a).get(MilitaryStatistics.Metric.HEADSHOTS)==1);check(!notices.isEmpty());check(!router.shot(c,WORLD,GUN,DATE));rejects(IllegalArgumentException.class,()->router.hit(bullet,a,WORLD,c,WORLD,GUN,10,false,1,DATE));
            }
        }finally{try(var files=Files.walk(dir)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+checks+" checks (server lifecycle, durable restore, isolation, combat ingress)");
    }
}
