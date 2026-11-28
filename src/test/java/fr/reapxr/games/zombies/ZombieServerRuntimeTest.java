package fr.reapxr.games.zombies;
import java.util.*;
import java.nio.file.*;
import static fr.reapxr.games.zombies.ZombieSessionTest.*;
public final class ZombieServerRuntimeTest {
 public static void main(String[] args)throws Exception{
  var root=Files.createTempDirectory("reapxr-runtime");try{
   var f=new Fake(root);var allowed=new boolean[]{true};var factory=new ZombieServerRuntime.Factory(){
    public boolean ready(List<UUID> members,int map){return allowed[0];}
    public ZombieSession create(UUID id,UUID leader,List<UUID> members,int map){f.id=id;return f.session(members.toArray(UUID[]::new));}
   };var r=new ZombieServerRuntime(factory);
   check(r.start(A,List.of(A,B),0,NOW,DATE)==ZombieServerRuntime.Start.BLOCKED);r.enable();
   check(r.start(A,List.of(A,A),0,NOW,DATE)==ZombieServerRuntime.Start.BLOCKED);check(r.start(A,List.of(B),0,NOW,DATE)==ZombieServerRuntime.Start.BLOCKED);check(r.start(A,List.of(A),3,NOW,DATE)==ZombieServerRuntime.Start.BLOCKED);
   allowed[0]=false;check(r.start(A,List.of(A,B),0,NOW,DATE)==ZombieServerRuntime.Start.BLOCKED);allowed[0]=true;
   check(r.start(A,List.of(A,B),0,NOW,DATE)==ZombieServerRuntime.Start.STARTED);var s=r.session(A).orElseThrow();check(r.session(B).orElseThrow()==s);check(r.byId(s.id()).orElseThrow()==s);check(r.count()==1);
   check(r.start(B,List.of(B,OTHER),0,NOW,DATE)==ZombieServerRuntime.Start.BUSY);check(!r.wave(B));check(!r.wave(OTHER));check(r.wave(A));r.tick(NOW,DATE);check(f.zombies.size()==1);
   f.failRemove=true;check(r.leave(B,NOW,DATE));check(r.count()==1);check(r.session(A).isPresent());check(r.start(A,List.of(A),0,NOW,DATE)==ZombieServerRuntime.Start.BUSY);f.failRemove=false;r.tick(NOW,DATE);check(r.count()==0);check(r.session(B).isEmpty());
   f.reports.clear();f.failEntry=B;check(r.start(A,List.of(A,B),0,NOW,DATE)==ZombieServerRuntime.Start.FAILED);check(r.count()==1);r.tick(NOW,DATE);check(r.count()==0);
   f.reports.clear();f.failEntry=null;check(r.start(A,List.of(A,B),0,NOW,DATE)==ZombieServerRuntime.Start.STARTED);f.failPersist=true;check(!r.stop(NOW,DATE));check(r.count()==1);check(r.start(OTHER,List.of(OTHER),0,NOW,DATE)==ZombieServerRuntime.Start.BLOCKED);f.failPersist=false;r.tick(NOW,DATE);check(r.stop(NOW,DATE));check(r.count()==0);
   var recovering = new ZombieServerRuntime(factory);
   recovering.enable();
   f.reports.clear();
   check(recovering.start(A,List.of(A,B),0,NOW,DATE)==ZombieServerRuntime.Start.STARTED);
   check(!recovering.recoverLogin(A));
   f.failPersist=true;
   check(recovering.leave(A,NOW,DATE));
   check(!recovering.recoverLogin(A)&&f.recovery.pending(A)&&recovering.count()==1);
   f.failPersist=false;
   check(recovering.recoverLogin(A)&&!f.recovery.pending(A)&&!f.recovery.pending(B));
   check(recovering.count()==0&&Arrays.equals(f.disk.get(A),new byte[]{1}));
   var rejected=new boolean[1];var t=new Thread(()->{try{r.count();}catch(IllegalStateException e){rejected[0]=true;}});t.start();t.join();check(rejected[0]);
  }finally{try(var files=Files.walk(root)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
  System.out.println("ZombieServerRuntimeTest: "+checks+" checks passed");
 }
}
