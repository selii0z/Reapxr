package fr.reapxr.games.core;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class MatchCleanupOrderTest {
    private static int checks;
    private static void check(boolean value){checks++;if(!value)throw new AssertionError("check "+checks);}
    private interface Step {void run()throws IOException;}
    private static void fails(Step step)throws IOException{checks++;try{step.run();}catch(IOException expected){return;}throw new AssertionError("Expected IOException");}
    private static final class World implements ServerMatchLifecycle.WorldPort {
        final Map<UUID,byte[]> inv=new HashMap<>();final Set<UUID> offline=new HashSet<>();
        final List<String> events=new ArrayList<>();boolean freezeFails,cleanFails,frozen;UUID restoreFails;
        public boolean legacyGameActive(){return false;}
        public byte[] capture(UUID p){return inv.get(p).clone();}
        public void prepare(GameCoordinator.Session s){frozen=false;events.add("prepare");}
        public void enter(UUID p,UUID id){inv.put(p,new byte[]{9});}
        public void quiesce(UUID id)throws IOException{events.add("freeze");if(freezeFails)throw new IOException("freeze");frozen=true;}
        public boolean restoreAndPersist(UUID p,byte[] data)throws IOException{
            events.add("restore:"+p);check(frozen);if(p.equals(restoreFails))throw new IOException("restore");if(offline.contains(p))return false;inv.put(p,data.clone());return true;
        }
        public void cleanup(UUID id)throws IOException{events.add("cleanup");check(frozen);if(cleanFails)throw new IOException("cleanup");}
        public void cleanupOrphans(){frozen=true;}
    }
    public static void main(String[] args)throws Exception{
        Path path=Files.createTempDirectory("fo-cleanup-order");try{
            UUID a=UUID.randomUUID(),b=UUID.randomUUID();var w=new World();w.inv.put(a,new byte[]{1});w.inv.put(b,new byte[]{2});var store=new SurvivalSnapshotStore(path);var life=new ServerMatchLifecycle(store,w);life.recoverBoot();
            var s=life.prepare(GameCoordinator.Mode.MATCH_A_MORT,Set.of(a,b));life.start(s.id());w.events.clear();w.freezeFails=true;
            fails(()->life.finish(s.id()));check(w.events.equals(List.of("freeze")));check(life.active().orElseThrow().phase()==GameCoordinator.Phase.CLEANUP);check(store.pending().size()==2);check(!life.canStartLegacy());check(w.inv.get(a)[0]==9&&w.inv.get(b)[0]==9);
            w.freezeFails=false;w.restoreFails=a;w.events.clear();fails(()->life.cleanup(s.id()));check(w.events.getFirst().equals("freeze"));check(w.events.contains("restore:"+a)&&w.events.contains("restore:"+b));check(!w.events.contains("cleanup"));check(store.pending().equals(Set.of(a))||new HashSet<>(store.pending()).equals(Set.of(a)));check(w.inv.get(b)[0]==2);
            w.restoreFails=null;w.cleanFails=true;w.events.clear();fails(()->life.cleanup(s.id()));check(w.events.equals(List.of("restore:"+a,"cleanup")));check(store.pending().isEmpty());check(w.inv.get(a)[0]==1);check(!life.canStartLegacy());
            w.cleanFails=false;w.events.clear();life.cleanup(s.id());check(w.events.equals(List.of("cleanup")));check(life.canStartLegacy());
            var next=life.prepare(GameCoordinator.Mode.DOMINATION,Set.of(a,b));life.start(next.id());w.events.clear();w.offline.add(b);life.abort(next.id());check(w.events.getFirst().equals("freeze"));check(w.events.getLast().equals("cleanup"));check(life.active().isEmpty());check(store.read(b).isPresent());check(!life.canStartLegacy(Set.of(b)));w.offline.clear();check(life.admitLogin(b)==ServerMatchLifecycle.LoginDisposition.NORMAL);check(w.inv.get(b)[0]==2);check(store.pending().isEmpty());
        }finally{try(var files=Files.walk(path)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+checks+" checks (quiesce before restoration, retry order, offline recovery)");
    }
}
