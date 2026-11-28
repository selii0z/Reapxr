package fr.reapxr.games.zombies;

import fr.reapxr.games.core.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static fr.reapxr.games.zombies.ZombieSessionTest.*;
import static fr.reapxr.games.zombies.ZombieServerRuntime.Start.*;

public final class ZombieArenaAccessTest {
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("reapxr-native-authority");
        try{
            var fake=new Fake(root);
            var store=new SurvivalSnapshotStore(root);
            var life=new ServerMatchLifecycle(store,new ServerMatchLifecycle.WorldPort(){
                public boolean legacyGameActive(){return false;}
                public byte[] capture(UUID p){return fake.inv.get(p).clone();}
                public void prepare(GameCoordinator.Session s){}
                public void enter(UUID p,UUID id){}
                public boolean restoreAndPersist(UUID p,byte[] b){fake.inv.put(p,b.clone());return true;}
                public void cleanup(UUID id){}public void cleanupOrphans(){}
            });
            life.recoverBoot();
            var runtime=new ZombieServerRuntime(new ZombieServerRuntime.Factory(){
                public boolean ready(List<UUID> members,int map){return true;}
                public ZombieSession create(UUID id,UUID leader,List<UUID> members,int map){fake.id=id;return fake.session(members.toArray(UUID[]::new));}
            },new ZombieServerRuntime.Reservation(){
                public boolean reserve(UUID id,Set<UUID> members)throws IOException{return life.reserveZombie(id,members);}
                public void release(UUID id)throws IOException{life.releaseZombie(id);}
            });
            var gate=new ZombieArenaAccess(runtime,(s,p,w)->WORLD.equals(w)&&life.zombieEquipmentLease(s,p));
            var pos=new ZombieCombat.Position(0,20,0);var zpos=new ZombieCombat.Position(3,20,0);
            var a=new ZombieArenaAccess.Player(A,WORLD,pos);var b=new ZombieArenaAccess.Player(B,WORLD,pos);
            var other=new ZombieArenaAccess.Player(OTHER,WORLD,pos);var wrongWorld=new ZombieArenaAccess.Player(A,"minecraft:overworld",pos);
            var outside=new ZombieArenaAccess.Player(A,WORLD,new ZombieCombat.Position(21,20,0));
            check(!gate.equipment(a));check(!gate.member(A));runtime.enable();check(runtime.start(A,List.of(A,B),0,NOW,DATE)==STARTED);
            var s=runtime.session(A).orElseThrow();check(gate.member(A));check(gate.equipment(a));check(gate.equipment(b));check(!gate.equipment(other));check(!gate.equipment(wrongWorld));check(!gate.equipment(outside));
            check(life.zombieEquipmentLease(s.id(),A));check(!life.zombieEquipmentLease(UUID.randomUUID(),A));check(!life.zombieEquipmentLease(s.id(),OTHER));
            check(!new ZombieArenaAccess(runtime,(id,p,w)->false).equipment(a));check(!new ZombieArenaAccess(runtime,(id,p,w)->{throw new IOException("lease");}).equipment(a));
            check(s.travel(A,true));check(gate.equipment(a));fake.where.put(A,ZombieSession.Presence.ARENA);check(!gate.equipment(a));fake.where.put(A,ZombieSession.Presence.SHOP);
            check(s.nextWave(A));s.tick(NOW,DATE);var id=fake.zombies.keySet().iterator().next();var z=new ZombieArenaAccess.Zombie(id,zpos);
            check(gate.playerHitsZombie(a,z));check(gate.zombieHitsPlayer(z,a));check(!gate.playerHitsZombie(other,z));check(!gate.zombieHitsPlayer(z,other));check(!gate.playerHitsZombie(wrongWorld,z));check(!gate.zombieHitsPlayer(z,outside));
            for(int i=1;i<=200;i++){
                var forged=new ZombieSpawnBridge.Identity(id.session(),id.world(),id.entity(),id.token()+i);
                var invalid=new ZombieArenaAccess.Zombie(forged,zpos);
                check(!gate.playerHitsZombie(a,invalid));check(!gate.zombieHitsPlayer(invalid,a));
            }
            for(var bad:List.of(new ZombieArenaAccess.Zombie(new ZombieSpawnBridge.Identity(UUID.randomUUID(),WORLD,id.entity(),id.token()),zpos),new ZombieArenaAccess.Zombie(id,new ZombieCombat.Position(40,20,0)))){
                check(!gate.playerHitsZombie(a,bad));check(!gate.zombieHitsPlayer(bad,a));
            }
            fake.where.put(A,ZombieSession.Presence.ABSENT);check(!gate.equipment(a));check(!gate.playerHitsZombie(a,z));check(!gate.zombieHitsPlayer(z,a));fake.where.put(A,ZombieSession.Presence.ARENA);
            check(s.fatalHit(A)==ZombieRun.FatalResult.DOWNED);check(!gate.equipment(a));check(!gate.playerHitsZombie(a,z));check(!gate.zombieHitsPlayer(z,a));check(gate.equipment(b));check(s.revive(B,A));check(gate.playerHitsZombie(a,z));
            check(s.death(id,A,zpos));check(!gate.playerHitsZombie(a,z));check(!gate.zombieHitsPlayer(z,a));
            fake.failPersist=true;check(runtime.leave(A,NOW,DATE));check(gate.member(A));check(!gate.equipment(a));check(!gate.equipment(b));check(life.zombieEquipmentLease(s.id(),A));fake.failPersist=false;runtime.tick(NOW,DATE);check(!gate.member(A));check(!life.zombieEquipmentLease(s.id(),A));check(!gate.equipment(a));
            // A native semantic verifier must complete before snapshot acknowledgment, including on retry.
            var recovery=new ZombieRecovery(store);var run=UUID.randomUUID();var calls=new int[1];var fail=new boolean[]{true};
            var nativePort=new ZombieRecovery.VerifiedPort(){
                public byte[] capture(UUID p){return new byte[]{1,2,3};}
                public void cleanup(UUID p,UUID id){check(id.equals(run));}
                public void restoreVerified(UUID p,byte[] expected)throws IOException{check(Arrays.equals(expected,new byte[]{1,2,3}));expected[0]=42;calls[0]++;if(fail[0])throw new IOException("disk verification");}
            };
            recovery.beforeEntry(A,run,nativePort);try{recovery.recover(A,run,nativePort);throw new AssertionError("Expected disk failure");}catch(IOException expected){check(true);}
            check(recovery.pending(A));check(calls[0]==1);fail[0]=false;check(recovery.recover(A,run,nativePort));check(!recovery.pending(A));check(calls[0]==2);
        }finally{try(var files=Files.walk(root)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("ZombieArenaAccessTest: "+checks+" checks passed");
    }
}
