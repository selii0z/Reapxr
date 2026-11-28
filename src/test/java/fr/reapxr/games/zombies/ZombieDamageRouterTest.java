package fr.reapxr.games.zombies;

import fr.reapxr.games.core.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static fr.reapxr.games.zombies.ZombieSessionTest.*;
import static fr.reapxr.games.zombies.ZombieDamageRouter.Route.*;
import static fr.reapxr.games.zombies.ZombieRun.FatalResult.*;

public final class ZombieDamageRouterTest {
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("reapxr-damage-routing");
        try{
            var fake=new Fake(root);
            var life=new ServerMatchLifecycle(new SurvivalSnapshotStore(root),new ServerMatchLifecycle.WorldPort(){
                public boolean legacyGameActive(){return false;}
                public byte[] capture(UUID p){return fake.inv.get(p).clone();}
                public void prepare(GameCoordinator.Session s){}
                public void enter(UUID p,UUID id){}
                public boolean restoreAndPersist(UUID p,byte[] b){fake.inv.put(p,b.clone());return true;}
                public void cleanup(UUID id){}public void cleanupOrphans(){}
            });life.recoverBoot();
            var runtime=new ZombieServerRuntime(new ZombieServerRuntime.Factory(){
                public boolean ready(List<UUID> members,int map){return true;}
                public ZombieSession create(UUID id,UUID leader,List<UUID> members,int map){fake.id=id;return fake.session(members.toArray(UUID[]::new));}
            },new ZombieServerRuntime.Reservation(){
                public boolean reserve(UUID id,Set<UUID> members)throws IOException{return life.reserveZombie(id,members);}
                public void release(UUID id)throws IOException{life.releaseZombie(id);}
            });
            var gate=new ZombieArenaAccess(runtime,(s,p,w)->WORLD.equals(w)&&life.zombieEquipmentLease(s,p));
            var router=new ZombieDamageRouter(runtime,gate);
            var pos=new ZombieCombat.Position(0,20,0);var zpos=new ZombieCombat.Position(3,20,0);
            var a=new ZombieArenaAccess.Player(A,WORLD,pos);var b=new ZombieArenaAccess.Player(B,WORLD,pos);
            var foreign=new ZombieArenaAccess.Player(ZombieSessionTest.OTHER,WORLD,pos);
            var afar=new ZombieArenaAccess.Player(B,WORLD,new ZombieCombat.Position(4,20,0));
            var wrongWorld=new ZombieArenaAccess.Player(B,"minecraft:overworld",pos);
            check(router.route(false,null,null,null,null,false)==ZombieDamageRouter.Route.OTHER);check(router.route(true,null,null,null,null,false)==DENY);
            runtime.enable();check(runtime.start(A,List.of(A,B),0,NOW,DATE)==ZombieServerRuntime.Start.STARTED);
            var s=runtime.session(A).orElseThrow();check(s.nextWave(A));s.tick(NOW,DATE);
            var id=fake.zombies.keySet().iterator().next();var z=new ZombieArenaAccess.Zombie(id,zpos);
            check(router.route(true,a,null,null,z,true)==PLAYER_TO_ZOMBIE);
            check(router.route(true,null,z,a,null,true)==ZOMBIE_TO_PLAYER);
            check(router.route(true,a,null,null,z,false)==DENY);
            check(router.route(true,null,z,a,null,false)==DENY);
            check(router.route(true,a,null,b,null,true)==DENY);
            check(router.route(true,foreign,null,null,z,true)==DENY);
            check(router.route(true,null,z,foreign,null,true)==DENY);
            check(router.route(true,null,z,wrongWorld,null,true)==DENY);
            for(int i=1;i<=200;i++){
                var bad=new ZombieArenaAccess.Zombie(new ZombieSpawnBridge.Identity(id.session(),id.world(),id.entity(),id.token()+i),zpos);
                check(router.route(true,a,null,null,bad,true)==DENY);
                check(router.incoming(bad,a,20,40).amount()==0);
            }
            check(router.gun(a,z,"tacz:ak47",10).orElseThrow()==10);
            check(router.gun(a,z,"tacz:ak47",Double.NaN).isEmpty());
            check(router.gun(a,z,"invalid",10).isEmpty());
            check(s.effects().pack(s.id(),WORLD,A,"tacz:ak47",true,1.5f));
            check(router.gun(a,z,"tacz:ak47",10).orElseThrow()==15);
            check(router.gun(b,z,"tacz:ak47",10).orElseThrow()==10);
            for(double bad:new double[]{0,-1,Double.NaN,Double.POSITIVE_INFINITY}){check(router.incoming(z,a,20,bad).amount()==0);check(router.incoming(z,a,bad,30).fatal()==DENIED);}
            check(router.incoming(z,a,20,3).amount()==3);
            check(router.incoming(z,a,3,5,7).amount()==7);check(s.life(A).orElseThrow()==ZombieRun.Life.ACTIVE);
            check(router.incoming(z,a,3,Double.NaN,7).amount()==0);
            check(router.blast(a,zpos,1,4).amount()==4);check(s.life(A).orElseThrow()==ZombieRun.Life.ACTIVE);
            check(router.blast(a,new ZombieCombat.Position(4,20,0),20).amount()==0);
            check(router.blast(a,zpos,20).amount()==4);
            var hit=router.incoming(z,a,3,3);check(hit.amount()==0&&hit.fatal()==DOWNED);check(s.life(A).orElseThrow()==ZombieRun.Life.DOWNED);
            check(router.incoming(z,a,1,100).fatal()==DENIED);check(router.gun(a,z,"tacz:ak47",10).isEmpty());
            check(!router.revive(a,b));check(!router.revive(afar,a));check(!router.revive(wrongWorld,a));check(!router.revive(foreign,a));check(router.revive(b,a));check(s.life(A).orElseThrow()==ZombieRun.Life.ACTIVE);check(!router.revive(b,a));
            check(router.blast(a,zpos,3).fatal()==DOWNED);check(router.incoming(z,b,1,2).fatal()==ELIMINATED);check(s.life(A).orElseThrow()==ZombieRun.Life.ELIMINATED);check(s.life(B).orElseThrow()==ZombieRun.Life.ELIMINATED);
            check(router.incoming(z,b,1,50).fatal()==DENIED);check(!router.revive(b,a));check(router.gun(b,z,"tacz:ak47",10).isEmpty());
            s.tick(NOW,DATE);check(s.state()==ZombieSession.State.CLOSED);check(fake.inv.get(A)[0]==1&&fake.inv.get(B)[0]==2);
        }finally{try(var files=Files.walk(root)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("ZombieDamageRouterTest: "+checks+" checks passed");
    }
}
