package fr.reapxr.games.core;
import java.io.*;
import java.util.*;
import java.time.*;
import java.nio.file.*;
import static fr.reapxr.games.core.OfflineAvatars.Kind.*;
import static fr.reapxr.games.core.ServerMatchLifecycle.LoginDisposition.*;

public final class OfflineAvatarsTest {
    static int checks;
    static void ok(boolean b){if(!b)throw new AssertionError("Avatar check "+(checks+1));checks++;}
    static class Port extends MilitaryMatchControllerTest.Port {
        final Map<UUID,UUID> bodies=new HashMap<>(); int parks,resumes,discards,projections; RoyaleMatch.View lastProjection; boolean enabled=true,failPark,failDiscard,allowResume=true; boolean verifyBody=true; UUID incorrectOwner;
        public Optional<UUID> physicalRoyaleBodyOwner(UUID session,UUID entity){if(!verifyBody)return Optional.empty();if(incorrectOwner!=null)return Optional.of(incorrectOwner);return bodies.entrySet().stream().filter(e->e.getValue().equals(entity)).map(Map.Entry::getKey).findFirst();}
        public boolean parkRoyaleBody(UUID session,UUID player,UUID entity,RoyaleMatch.View view)throws IOException{
            parks++; if(!enabled)return false;ok(bodies.putIfAbsent(player,entity)==null);if(failPark)throw new IOException("partial park");return true;
        }
        public void projectRoyaleBody(UUID session,UUID player,UUID entity,RoyaleMatch.View view){projections++;lastProjection=view;}
        public boolean resumeRoyaleBody(UUID session,UUID player,UUID entity,RoyaleMatch.View view){resumes++;ok(entity.equals(bodies.get(player)));if(!allowResume)return false;bodies.remove(player);return true;}
        public void discardRoyaleBody(UUID session,UUID player,UUID entity)throws IOException{discards++;if(failDiscard)throw new IOException("discard");ok(bodies.remove(player,entity)||!bodies.containsKey(player));}
        @Override public boolean restoreAndPersist(UUID player,byte[] data){ok(!bodies.containsKey(player));return super.restoreAndPersist(player,data);}
    }
    public static void main(String[] args)throws Exception{
        UUID a=UUID.randomUUID(),b=UUID.randomUUID(),s=UUID.randomUUID(),other=UUID.randomUUID();var roster=Set.of(a,b,other);
        var leases=new OfflineAvatars(s,Set.of(a,b),roster);leases.reserve(other,ARENA_RESERVATION);ok(leases.get(other).isEmpty());leases.reserve(a,ARENA_RESERVATION);var first=leases.get(a).orElseThrow();ok(!roster.contains(first.entity()));ok(first.session().equals(s));leases.reserve(a,ROYALE_BODY);ok(leases.get(a).orElseThrow().equals(first));var p=new Port();leases.discard(a,p);ok(p.discards==0);ok(leases.get(a).isEmpty());leases.reserve(a,ARENA_RESERVATION);ok(!leases.get(a).orElseThrow().entity().equals(first.entity()));
        Path root=Files.createTempDirectory("offline-avatars");try(var store=new MilitaryProfileStore(root.resolve("profiles"))){
            var cat=ArmoryCatalog.base();var service=new MilitaryProgressService(store,cat,n->1000,n->500);var templates=root.resolve("templates");ArenaWorkspaceTest.fixture(templates,"br");
            var maps=new ArenaSessionManager(new ArenaWorkspace(templates,root.resolve("work"),100000,new ArenaWorkspaceTest.Loader()),"field:arena",List.of(MilitaryMatchControllerTest.map("br",true)));var snapshots=new SurvivalSnapshotStore(root.resolve("survival"));
            var c=new MilitaryMatchController(p,maps,snapshots,store,service,cat,"field:arena",Clock.systemUTC(),new Random(17),1);c.recoverBoot();
            var base=MilitaryMatchControllerTest.br(a);var fighters=new ArrayList<>(base.royale());fighters.set(1,new RoyaleMatch.Fighter(b,1,false));var plan=new GamesLobby.Plan(base.settings(),Set.of(a,b),List.of(),fighters,true);
            UUID session=c.launch(plan);ok(c.physicalRoster(session).isEmpty());c.tick();ok(c.physicalRoster(session).size()==16);ok(c.physicalRoster(UUID.randomUUID()).isEmpty());int equips=p.equipCalls;c.disconnect(a);ok(c.physicalRoster(session).stream().noneMatch(m->m.fighter().equals(a)));ok(c.royaleBodyOwner(session,a).isEmpty());ok(c.hit(UUID.randomUUID(),b,"field:arena",a,"field:arena","tacz:glock_17",20,false,1)==0);c.tick();UUID body=p.bodies.get(a);ok(body!=null);var member=c.physicalRoster(session).stream().filter(m->m.fighter().equals(a)).findFirst().orElseThrow();ok(member.entity().equals(body)&&member.kind()==PhysicalMatchFrame.Kind.BODY&&member.armor()==100);ok(c.royaleBodyOwner(session,body).orElseThrow().equals(a));ok(c.royaleBodyOwner(UUID.randomUUID(),body).isEmpty());ok(c.replacementIdentity(session,a).isEmpty());c.disconnect(a);c.tick();ok(p.parks==1);ok(!c.shot(a,"field:arena","tacz:glock_17"));UUID projectile=UUID.randomUUID();String dim="field:arena",gun="tacz:glock_17";
            ok(c.hitPhysical(projectile,b,dim,a,dim,false,gun,20,false,2)==0);
            ok(c.hitPhysical(projectile,b,dim,body,dim,false,gun,20,false,2)==0);
            ok(c.hitPhysical(projectile,b,dim,a,dim,true,gun,20,false,2)==0);
            ok(c.hitPhysical(projectile,b,dim,UUID.randomUUID(),dim,true,gun,20,false,2)==0);
            ok(c.hitPhysical(projectile,b,"field:outside",body,dim,true,gun,20,false,2)==0);
            ok(c.hitPhysical(projectile,b,dim,body,"field:outside",true,gun,20,false,2)==0);
            p.verifyBody=false;ok(c.hitPhysical(projectile,b,dim,body,dim,true,gun,20,false,2)==0);p.verifyBody=true;
            p.incorrectOwner=b;ok(c.hitPhysical(projectile,b,dim,body,dim,true,gun,20,false,2)==0);p.incorrectOwner=null;
            ok(c.hitPhysical(projectile,body,dim,b,dim,false,gun,20,false,2)==0);
            ok(c.hitPhysical(projectile,b,dim,body,dim,true,gun,20,false,2)==20);
            ok(c.hitPhysical(projectile,b,dim,body,dim,true,gun,20,false,2)==0);ok(p.lastProjection.fighter().id().equals(a));ok(p.lastProjection.armor()==80);ok(c.physicalRoster(session).stream().filter(m->m.fighter().equals(a)).findFirst().orElseThrow().armor()==80);int projections=p.projections;c.tick();ok(p.projections>projections);
            p.allowResume=false;ok(c.login(a)==BLOCKED);ok(c.royaleBodyOwner(session,body).isPresent());p.allowResume=true;ok(c.login(a)==RESUMED);ok(c.physicalRoster(session).stream().anyMatch(m->m.fighter().equals(a)&&m.entity().equals(a)&&m.kind()==PhysicalMatchFrame.Kind.PLAYER));ok(c.physicalRoster(session).stream().noneMatch(m->m.entity().equals(body)));ok(c.royaleBodyOwner(session,body).isEmpty());ok(c.hitPhysical(UUID.randomUUID(),b,dim,body,dim,true,gun,20,false,3)==0);ok(p.bodies.isEmpty());ok(p.equipCalls==equips);c.disconnect(a);c.tick();ok(!body.equals(p.bodies.get(a)));c.recover();ok(p.bodies.isEmpty());ok(c.available());ok(snapshots.pending().isEmpty());
            session=c.launch(plan);c.tick();p.enabled=false;c.disconnect(a);c.tick();int parks=p.parks;c.tick();ok(p.parks==parks);ok(c.hit(UUID.randomUUID(),b,"field:arena",a,"field:arena","tacz:glock_17",20,false,1)==0);ok(c.login(a)==RESUMED);c.recover();p.enabled=true;
            session=c.launch(plan);c.tick();p.failPark=true;c.disconnect(a);try{c.tick();throw new AssertionError("Expected park failure");}catch(IOException expected){ok(c.faulty());}ok(c.login(a)==BLOCKED);ok(snapshots.read(a).isPresent());p.failPark=false;p.failDiscard=true;try{c.recover();throw new AssertionError("Expected discard failure");}catch(IOException expected){ok(c.faulty());}ok(snapshots.read(a).isPresent());p.failDiscard=false;c.recover();ok(c.available());ok(p.bodies.isEmpty());ok(snapshots.pending().isEmpty());
        }finally{try(var files=Files.walk(root)){for(var f:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}}
        System.out.println("PASS: "+checks+" checks (offline avatar leases, BR handoff, blocked resume, cleanup and partial failure)");
    }
}
