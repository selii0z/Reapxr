package fr.reapxr.games.zombies;

import fr.reapxr.games.core.SurvivalSnapshotStore;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

public final class ZombieLifeTest {
    static int checks;
    static final UUID A=new UUID(1,1),B=new UUID(1,2),C=new UUID(1,3),SESSION=new UUID(1,4);
    static void check(boolean ok){checks++;if(!ok)throw new AssertionError("check "+checks);}
    static class LifePort implements ZombieRun.LifePort {
        boolean allow=true;int calls;
        public boolean revive(UUID h,UUID t){calls++;return allow;}
        public boolean move(UUID p,boolean shop){calls++;return allow;}
    }
    static ZombieRun run(UUID... ids){return new ZombieRun(List.of(ids),0,false,1);}
    static class RecoveryPort implements ZombieRecovery.Port {
        byte[] live={1,2,3},saved={1,2,3};int cleanup,restore,persist;int fail;
        public byte[] capture(UUID id){return live.clone();}
        public void cleanup(UUID id,UUID s)throws IOException{cleanup++;if(fail==1)throw new IOException("cleanup");}
        public void restore(UUID id,byte[] bytes){restore++;live=fail==2?new byte[]{9}:bytes.clone();}
        public void persist(UUID id)throws IOException{persist++;if(fail==3)throw new IOException("persist");saved=fail==4?new byte[]{9}:live.clone();if(fail==5)live=new byte[]{9};}
        public byte[] readPersisted(UUID id){return saved.clone();}
    }
    public static void main(String[] args)throws Exception {
        var p=new LifePort();var r=run(A,B);check(r.begin());check(r.fatalHit(A)==ZombieRun.FatalResult.DOWNED);check(r.life(A)==ZombieRun.Life.DOWNED);check(r.bleedoutRemaining(A)==600);check(!r.canInteract(A,false,false));check(!r.activateDouble(A));check(!r.revive(A,A,p));check(!r.revive(C,A,p));check(!r.revive(A,B,p));check(p.calls==0);
        p.allow=false;check(!r.revive(B,A,p));check(r.life(A)==ZombieRun.Life.DOWNED);p.allow=true;check(r.revive(B,A,p));check(!r.revive(B,A,p));check(r.life(A)==ZombieRun.Life.ACTIVE);check(r.canInteract(A,false,true));check(r.bleedoutRemaining(A)==0);
        check(r.fatalHit(A)==ZombieRun.FatalResult.DOWNED);for(int i=1;i<600;i++){r.tick();check(r.life(A)==ZombieRun.Life.DOWNED);check(r.bleedoutRemaining(A)==600-i);}r.tick();check(r.life(A)==ZombieRun.Life.ELIMINATED);check(!r.revive(B,A,p));check(r.fatalHit(B)==ZombieRun.FatalResult.ELIMINATED);check(r.view(B).phase()==ZombieRun.Phase.FINISHED);
        r=run(A,B);check(r.begin());check(r.fatalHit(A)==ZombieRun.FatalResult.DOWNED);check(r.fatalHit(B)==ZombieRun.FatalResult.ELIMINATED);check(r.life(A)==ZombieRun.Life.ELIMINATED);check(r.view(A).phase()==ZombieRun.Phase.FINISHED);
        r=run(A);check(r.begin());check(r.fatalHit(A)==ZombieRun.FatalResult.ELIMINATED);check(r.view(A).phase()==ZombieRun.Phase.FINISHED);
        r=run(A,B);check(r.travel(A,true,p));check(!r.begin());p.allow=false;check(!r.travel(A,false,p));check(!r.begin());p.allow=true;check(r.travel(A,false,p));check(r.begin());check(!r.travel(A,true,p));check(r.fatalHit(A)==ZombieRun.FatalResult.DOWNED);check(!r.travel(A,true,p));r.presence(A,false,false);check(!r.revive(B,A,p));r.presence(A,true,false);check(r.revive(B,A,p));
        // Finish a wave, then verify shop travel and ready timer.
        int i=0;while(r.view(A).phase()==ZombieRun.Phase.FIGHT){var s=r.requestSpawn().orElseThrow();UUID e=new UUID(2,++i);check(r.confirmSpawn(s,e));check(r.death(e,s.token(),B));}check(r.travel(B,true,p));for(i=0;i<100;i++)r.tick();check(!r.begin());check(r.travel(B,false,p));check(r.begin());
        Path dir=Files.createTempDirectory("reapxr-zombie-life");try {
            var store=new SurvivalSnapshotStore(dir);var rec=new ZombieRecovery(store);var port=new RecoveryPort();rec.beforeEntry(A,SESSION,port);check(rec.pending(A));port.live=new byte[]{7};
            try{rec.recover(A,C,port);throw new AssertionError();}catch(IOException ok){check(rec.pending(A));check(port.cleanup==0);}
            for(int fail=1;fail<=5;fail++){port.fail=fail;try{rec.recover(A,SESSION,port);throw new AssertionError();}catch(IOException ok){check(rec.pending(A));}}
            port.fail=0;check(rec.recover(A,SESSION,port));check(Arrays.equals(port.live,new byte[]{1,2,3}));check(!rec.pending(A));check(!rec.recover(A,SESSION,port));
        }finally{try(var files=Files.walk(dir)){for(Path f:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}}
        System.out.println("ZombieLifeTest: "+checks+" checks passed");
    }
}
