package fr.reapxr.games.zombies;
import fr.reapxr.games.core.*;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static fr.reapxr.games.zombies.ZombieSession.*;
import fr.reapxr.games.zombies.ZombieSpawnBridge.Identity;
public final class ZombieSessionTest {
 static int checks;static void check(boolean b){if(!b)throw new AssertionError("check "+(checks+1));checks++;}
 static final UUID A=new UUID(1,1),B=new UUID(1,2),OTHER=new UUID(1,3);
 static final String WORLD="reapxr:arena";
 static final Instant NOW=Instant.parse("2026-11-28T07:00:00Z");static final LocalDate DATE=LocalDate.of(2026,11,28);
 static final ArenaDefinition.Bounds BOUNDS=new ArenaDefinition.Bounds(new ArenaDefinition.Block(-20,0,-20),new ArenaDefinition.Block(20,100,20));
 static final class Fake implements Host,ZombieSpawnBridge.Port,ZombieCombat.Port,ZombieInteractions.World {
  UUID id=UUID.randomUUID();final Map<UUID,byte[]> inv=new HashMap<>(),disk=new HashMap<>();final Map<UUID,Presence> where=new HashMap<>();
  final Map<Identity,ZombieRun.Spawn> zombies=new LinkedHashMap<>();final Map<UUID,Optional<ZombieRun.Result>> reports=new HashMap<>();final List<String> log=new ArrayList<>();final Map<UUID,ZombieHud.View> huds=new HashMap<>();
  final Map<UUID,ZombieRun.Life> projected=new HashMap<>();boolean failProjection;
  public void project(UUID p,UUID id,ZombieRun.Life life)throws IOException{if(failProjection)throw new IOException("projection");projected.put(p,life);}
  boolean reserved,failRemove,failSettle,failPersist,failMove,denyReserve,failClear,failRelease;UUID failEntry,failCapture;int releases,enters;ZombieRecovery recovery;
  Fake(Path dir)throws IOException{recovery=new ZombieRecovery(new SurvivalSnapshotStore(dir));for(UUID p:List.of(A,B,OTHER)){inv.put(p,new byte[]{(byte)p.getLeastSignificantBits()});where.put(p,Presence.ABSENT);}}
  public boolean reserve(UUID s,List<UUID> members){check(s.equals(id));if(denyReserve||reserved)return false;reserved=true;return true;}
  public void enter(UUID p,UUID s,long seq,int board,LocalDate date)throws IOException{check(reserved);check(recovery.pending(p));enters++;log.add("enter:"+p);inv.put(p,new byte[]{99});where.put(p,Presence.ARENA);if(p.equals(failEntry))throw new IOException("entry");}
  public Presence presence(UUID p){return where.getOrDefault(p,Presence.ABSENT);}
  public void hud(UUID p,UUID s,Optional<ZombieHud.View> v){if(v.isPresent())huds.put(p,v.get());else huds.remove(p);}
  public void settle(UUID p,UUID s,long seq,Optional<ZombieRun.Result> r,Instant end,LocalDate date)throws IOException{check(end.equals(NOW)&&date.equals(DATE));if(failSettle)throw new IOException("profile");check(!reports.containsKey(p));reports.put(p,r);}
  public void clearArena(UUID s)throws IOException{check(zombies.isEmpty());if(failClear)throw new IOException("clear");}
  public void release(UUID s)throws IOException{if(failRelease)throw new IOException("release");check(reserved);check(zombies.isEmpty());for(UUID p:List.of(A,B))check(!recovery.pending(p));reserved=false;releases++;}
  public byte[] capture(UUID p)throws IOException{if(p.equals(failCapture))throw new IOException("capture");log.add("capture:"+p);return inv.get(p).clone();}
  public void cleanup(UUID p,UUID s){check(zombies.isEmpty());where.put(p,Presence.ABSENT);}
  public void restore(UUID p,byte[] b){inv.put(p,b.clone());} public void persist(UUID p)throws IOException{if(failPersist)throw new IOException("persist");disk.put(p,inv.get(p).clone());}public byte[] readPersisted(UUID p){return disk.get(p).clone();}
  public boolean revive(UUID h,UUID t){return true;}public boolean move(UUID p,boolean shop){if(failMove)return false;where.put(p,shop?Presence.SHOP:Presence.ARENA);return true;}
  public boolean spawn(Identity id,ZombieRun.Spawn s){zombies.put(id,s);return true;}public ZombieSpawnBridge.Presence presence(Identity id){return zombies.containsKey(id)?ZombieSpawnBridge.Presence.LIVE:ZombieSpawnBridge.Presence.ABSENT;}public boolean remove(Identity id){if(failRemove)return false;zombies.remove(id);return true;}
  public Optional<ZombieCombat.Position> player(UUID p){return presence(p)==Presence.ARENA?Optional.of(new ZombieCombat.Position(0,20,0)):Optional.empty();}public Optional<ZombieCombat.Position> zombie(Identity i){return zombies.containsKey(i)?Optional.of(new ZombieCombat.Position(3,20,0)):Optional.empty();}
  public void target(Identity i,Optional<UUID> p){}public void visual(ZombieCombat.Position p){}public void blast(UUID p,ZombieCombat.Position at,float damage){}
  public Optional<ZombieInteractions.Actor> actor(UUID p){return presence(p)!=Presence.ABSENT?Optional.of(new ZombieInteractions.Actor(id,WORLD,new ZombieInteractions.Position(0,20,0))):Optional.empty();}public Optional<ZombieInteractions.Target> target(ZombieCommerce.Access a,long target){return Optional.of(new ZombieInteractions.Target(a,target,id,WORLD,new ZombieInteractions.Position(0,20,0)));}
  public boolean visible(UUID p,ZombieInteractions.Target t){return true;}public boolean authorize(UUID p,ZombieCommerce.Access a,long t){return true;}public boolean give(UUID p,ZombieShopRules.Offer o,int units){return true;}public boolean pack(UUID p,float m){return true;}public boolean perk(UUID p,ZombieRules.Perk k){return true;}public boolean openZone(UUID p,ZombieShopRules.Zone z){return true;}public boolean power(UUID p,ZombieCommerce.Drop d){return true;}public boolean available(ZombieShopRules.Offer o){return true;}
  ZombieSession session(UUID... members){return new ZombieSession(id,1,A,List.of(members),0,false,42,WORLD,BOUNDS,recovery,this,this,this,this);}
 }
 public static void main(String[] args)throws Exception{
  Path root=Files.createTempDirectory("reapxr-session");try{
   var f=new Fake(root.resolve("success"));var s=f.session(A,B);check(s.state()==State.NEW);check(s.start(NOW,DATE));check(s.state()==State.READY);check(f.log.subList(0,2).stream().allMatch(x->x.startsWith("capture")));check(!s.start(NOW,DATE));check(!s.nextWave(B));check(!s.nextWave(OTHER));
   check(s.travel(A,true));var connection=new Object();var open=s.openShop(A,connection).orElseThrow();check(s.openShop(B,connection).isEmpty());f.failMove=true;check(!s.nextWave(A));f.failMove=false;check(s.nextWave(A));check(s.state()==State.RUNNING);check(s.buy(A,connection,new ZombieShopProtocol.Request(open.token(),1,200,1)).isEmpty());check(!s.travel(A,true));
   for(int i=0;i<30;i++)s.tick(NOW,DATE);check(f.huds.size()==2);check(f.zombies.size()==8);check(s.hud(A).orElseThrow().wave().remaining()==8);
   for(var z:List.copyOf(f.zombies.keySet())){check(s.death(z,A,new ZombieCombat.Position(3,20,0)));check(!s.death(z,A,new ZombieCombat.Position(3,20,0)));}
   check(s.hud(A).orElseThrow().wave().completed()==1);check(!s.nextWave(A));check(s.travel(A,true));check(s.openShop(A,connection).isPresent());for(int i=0;i<100;i++)s.tick(NOW,DATE);check(f.zombies.isEmpty());check(s.nextWave(A));s.tick(NOW,DATE);
   check(s.fatalHit(A)==ZombieRun.FatalResult.DOWNED);check(s.revive(B,A));check(s.fatalHit(A)==ZombieRun.FatalResult.DOWNED);check(s.fatalHit(B)==ZombieRun.FatalResult.ELIMINATED);
   f.failRemove=true;s.tick(NOW,DATE);check(s.state()==State.CLOSING);check(f.reserved&&f.recovery.pending(A));check(s.openShop(A,connection).isEmpty());check(f.reports.isEmpty());
   f.failRemove=false;f.failClear=true;check(!s.retryClose());check(f.reports.isEmpty());f.failClear=false;f.failSettle=true;f.failPersist=true;check(!s.retryClose());check(f.recovery.pending(A));
   f.failSettle=false;check(!s.retryClose());check(f.reports.size()==2);check(f.reports.get(A).orElseThrow().waves()==1);check(f.reports.get(A).orElseThrow().kills()==8);f.failPersist=false;f.failRelease=true;check(!s.retryClose());check(!f.recovery.pending(A));check(f.reserved);f.failRelease=false;check(s.retryClose());check(s.retryClose());check(f.releases==1);check(f.inv.get(A)[0]==1&&f.inv.get(B)[0]==2);check(f.huds.isEmpty());check(!s.nextWave(A));
   f=new Fake(root.resolve("entry"));s=f.session(A,B);f.failEntry=B;check(!s.start(NOW,DATE));check(s.state()==State.CLOSING);check(s.retryClose());check(f.reports.size()==2&&f.reports.values().stream().allMatch(Optional::isEmpty));check(f.inv.get(A)[0]==1&&f.inv.get(B)[0]==2);
   f=new Fake(root.resolve("capture"));s=f.session(A,B);f.failCapture=B;check(!s.start(NOW,DATE));check(f.enters==0);f.failCapture=null;check(s.retryClose());check(f.reports.isEmpty());check(f.inv.get(A)[0]==1);
   f=new Fake(root.resolve("disconnect"));s=f.session(A,B);check(s.start(NOW,DATE));check(s.nextWave(A));s.tick(NOW,DATE);f.where.put(B,Presence.ABSENT);s.tick(NOW,DATE);check(s.state()==State.CLOSED);check(f.reports.values().stream().allMatch(Optional::isEmpty));check(f.releases==1);
   f=new Fake(root.resolve("projection"));s=f.session(A,B);check(s.start(NOW,DATE));check(s.nextWave(A));s.tick(NOW,DATE);check(f.projected.get(A)==ZombieRun.Life.ACTIVE);check(s.fatalHit(A)==ZombieRun.FatalResult.DOWNED);s.tick(NOW,DATE);check(f.projected.get(A)==ZombieRun.Life.DOWNED);f.failProjection=true;s.tick(NOW,DATE);check(s.state()==State.CLOSED);check(f.reports.values().stream().allMatch(Optional::isEmpty));check(f.inv.get(A)[0]==1&&f.inv.get(B)[0]==2);
   f=new Fake(root.resolve("reserve"));s=f.session(A);f.denyReserve=true;check(!s.start(NOW,DATE));check(s.state()==State.CLOSED);check(f.enters==0);
   var sequenceHost = new Fake(root.resolve("sequence"));
   var failedSequence = new ZombieSession(sequenceHost.id, () -> {
       check(sequenceHost.reserved);
       throw new IOException("match counter");
   }, A, List.of(A), 0, false, 42, WORLD, BOUNDS, sequenceHost.recovery,
           sequenceHost, sequenceHost, sequenceHost, sequenceHost);
   check(!failedSequence.start(NOW, DATE));
   check(failedSequence.retryClose());
   check(sequenceHost.releases == 1 && !sequenceHost.reserved && sequenceHost.enters == 0);
   check(!sequenceHost.recovery.pending(A));
  }finally{try(var files=Files.walk(root)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
  System.out.println("ZombieSessionTest: "+checks+" checks passed");
 }
}
