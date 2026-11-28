package fr.reapxr.games.core;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static fr.reapxr.games.core.ServerMatchLifecycle.LoginDisposition.*;
public final class PresenceTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static final class World implements ServerMatchLifecycle.WorldPort {
        final Set<UUID> offline=new HashSet<>(), left=new HashSet<>();
        final Map<UUID,byte[]> inv=new HashMap<>();boolean failDepart,allowResume=true;int resumes,cleans;
        public boolean legacyGameActive(){return false;}
        public byte[] capture(UUID p){return inv.get(p).clone();}
        public void prepare(GameCoordinator.Session s){}
        public void enter(UUID p,UUID s){inv.put(p,new byte[]{9});}
        public boolean restoreAndPersist(UUID p,byte[] data){if(offline.contains(p))return false;inv.put(p,data.clone());return true;}
        public void cleanup(UUID s){cleans++;}
        public void cleanupOrphans(){}
        public boolean resume(UUID p,UUID s){resumes++;return allowResume&&!left.contains(p)&&!offline.contains(p);}
        public void depart(UUID p,UUID s)throws IOException{if(failDepart)throw new IOException("departure");left.add(p);}
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("presence");try{
            UUID a=UUID.randomUUID(),b=UUID.randomUUID(),outsider=UUID.randomUUID();var store=new SurvivalSnapshotStore(dir);var w=new World();w.inv.put(a,new byte[]{1});w.inv.put(b,new byte[]{2});var life=new ServerMatchLifecycle(store,w);
            check(life.admitLogin(a)==BLOCKED);life.recoverBoot();check(life.admitLogin(outsider)==NORMAL);
            var s=life.prepare(GameCoordinator.Mode.MATCH_A_MORT,Set.of(a,b));life.start(s.id());
            check(life.admitLogin(a)==RESUMED);check(w.inv.get(a)[0]==9);check(store.read(a).isPresent());check(w.resumes==1);
            w.allowResume=false;check(life.admitLogin(a)==BLOCKED);w.allowResume=true;
            w.failDepart=true;try{life.leave(s.id(),a);throw new AssertionError("expected failure");}catch(IOException expected){checks++;}
            check(life.admitLogin(a)==BLOCKED);check(store.read(a).isPresent());check(w.inv.get(a)[0]==9);
            w.failDepart=false;check(life.leave(s.id(),a));check(w.left.contains(a));check(w.inv.get(a)[0]==1);check(store.read(a).isEmpty());check(life.admitLogin(a)==NORMAL);check(life.active().isPresent());
            check(life.leave(s.id(),a));check(w.inv.get(a)[0]==1);check(life.active().isPresent());
            w.offline.add(b);check(!life.leave(s.id(),b));check(life.active().isEmpty());check(w.cleans==1);check(store.read(b).isPresent());check(life.admitLogin(b)==BLOCKED);w.offline.clear();check(life.admitLogin(b)==NORMAL);check(w.inv.get(b)[0]==2);check(store.pending().isEmpty());
            w.left.clear();var next=life.prepare(GameCoordinator.Mode.DOMINATION,Set.of(a));life.start(next.id());check(life.admitLogin(a)==RESUMED);life.finish(next.id());check(life.admitLogin(a)==NORMAL);check(w.inv.get(a)[0]==1);
        }finally{try(var files=Files.walk(dir)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+checks+" checks (login gating, resume, voluntary departure, offline recovery)");
    }
}
