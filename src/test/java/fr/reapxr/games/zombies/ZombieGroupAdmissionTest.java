package fr.reapxr.games.zombies;

import fr.reapxr.games.core.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static fr.reapxr.games.zombies.ZombieSessionTest.*;
import static fr.reapxr.games.zombies.ZombieServerRuntime.Start.*;

public final class ZombieGroupAdmissionTest {
    private static void rejects(Runnable action){try{action.run();throw new AssertionError("Expected rejection");}catch(IllegalStateException expected){check(true);}}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("reapxr-group-admission");
        try{
            var fake=new Fake(root);
            UUID d=new UUID(1,4),e=new UUID(1,5);
            fake.inv.put(d,new byte[]{4});fake.where.put(d,ZombieSession.Presence.ABSENT);
            var store=new SurvivalSnapshotStore(root);
            var lifecycle=new ServerMatchLifecycle(store,new ServerMatchLifecycle.WorldPort(){
                public boolean legacyGameActive(){return false;}
                public byte[] capture(UUID p){return fake.inv.get(p).clone();}
                public void prepare(GameCoordinator.Session s){}
                public void enter(UUID p,UUID id){}
                public boolean restoreAndPersist(UUID p,byte[] b){fake.inv.put(p,b.clone());return true;}
                public void cleanup(UUID id){}public void cleanupOrphans(){}
            });
            var releaseFailure=new boolean[1];
            var reservation=new ZombieServerRuntime.Reservation(){
                public boolean reserve(UUID id,Set<UUID> members)throws IOException{return lifecycle.reserveZombie(id,members);}
                public void release(UUID id)throws IOException{if(releaseFailure[0])throw new IOException("lease release");lifecycle.releaseZombie(id);}
            };
            var runtime=new ZombieServerRuntime(new ZombieServerRuntime.Factory(){
                public boolean ready(List<UUID> members,int map){return true;}
                public ZombieSession create(UUID id,UUID leader,List<UUID> members,int map){fake.id=id;return new ZombieSession(id,1,leader,members,map,false,42,WORLD,BOUNDS,fake.recovery,fake,fake,fake,fake);}
            },reservation);
            var party=new PartyRegistry();var group=party.create(A);var online=new HashSet<>(List.of(A,B,OTHER,d,e));
            for(UUID member:List.of(B,OTHER,d)){party.invite(A,member,0,100);party.accept(member,group.id(),1,5);}
            check(runtime.hasSharedReservation());runtime.enable();
            check(runtime.startGroup(A,party,online::contains,0,NOW,DATE)==BUSY);check(!lifecycle.zombieReserved());
            lifecycle.recoverBoot();
            check(runtime.startGroup(B,party,online::contains,0,NOW,DATE)==NOT_LEADER);
            online.remove(d);check(runtime.startGroup(A,party,online::contains,0,NOW,DATE)==OFFLINE);online.add(d);
            party.invite(A,e,0,100);party.accept(e,group.id(),1,5);check(runtime.startGroup(A,party,online::contains,0,NOW,DATE)==GROUP_TOO_LARGE);party.leave(e);
            var pvp=lifecycle.prepare(GameCoordinator.Mode.DOMINATION,Set.of(B));check(runtime.startGroup(A,party,online::contains,0,NOW,DATE)==BUSY);lifecycle.start(pvp.id());lifecycle.finish(pvp.id());
            check(runtime.startGroup(A,party,online::contains,0,NOW,DATE)==STARTED);
            var session=runtime.session(A).orElseThrow();check(session.members().equals(List.of(A,B,OTHER,d)));check(runtime.session(d).orElseThrow()==session);
            check(lifecycle.zombieReserved()&&!lifecycle.canStartLegacy());check(lifecycle.active().isEmpty());
            check(lifecycle.admitLogin(B)==ServerMatchLifecycle.LoginDisposition.BLOCKED);check(!lifecycle.recoverLogin(B));
            check(lifecycle.equipmentState(B,session.id(),true)==EquipmentIsolation.State.LOCKED);
            check(lifecycle.admitLogin(e)==ServerMatchLifecycle.LoginDisposition.NORMAL);
            for(var mode:List.of(GameCoordinator.Mode.BATTLE_ROYALE,GameCoordinator.Mode.DOMINATION,GameCoordinator.Mode.MATCH_A_MORT)){
                try{lifecycle.prepare(mode,Set.of(e));throw new AssertionError("PvP while Zombies");}catch(IllegalStateException expected){check(true);}
            }
            rejects(()->{try{lifecycle.releaseZombie(UUID.randomUUID());}catch(IOException ex){throw new AssertionError(ex);}});
            try{lifecycle.releaseZombie(session.id());throw new AssertionError("Release with snapshots");}catch(IOException expected){check(true);}
            check(runtime.startGroup(e,party,online::contains,0,NOW,DATE)==BUSY);check(!runtime.wave(B));
            party.leave(B);check(session.members().contains(B));check(runtime.wave(A));runtime.tick(NOW,DATE);check(fake.zombies.size()==1);
            fake.failPersist=true;check(runtime.leave(B,NOW,DATE));check(lifecycle.zombieReserved());check(runtime.count()==1);
            fake.failPersist=false;releaseFailure[0]=true;runtime.tick(NOW,DATE);check(session.state()==ZombieSession.State.CLOSED);check(runtime.count()==1);check(lifecycle.zombieReserved());
            releaseFailure[0]=false;runtime.tick(NOW,DATE);check(runtime.count()==0);check(lifecycle.canStartLegacy());check(store.pending().isEmpty());
            fake.reports.clear();check(runtime.startGroup(A,party,online::contains,0,NOW,DATE)==STARTED);check(runtime.session(A).orElseThrow().members().size()==3);check(runtime.stop(NOW,DATE));check(lifecycle.canStartLegacy());
        }finally{try(var files=Files.walk(root)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("ZombieGroupAdmissionTest: "+checks+" checks passed");
    }
}
