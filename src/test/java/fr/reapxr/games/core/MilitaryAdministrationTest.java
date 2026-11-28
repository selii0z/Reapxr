package fr.reapxr.games.core;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;

public final class MilitaryAdministrationTest {
    private static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    interface Action{void run()throws Exception;}
    static void reject(Class<? extends Throwable> type,Action a)throws Exception{try{a.run();throw new AssertionError("Expected "+type);}catch(Exception e){check(type.isInstance(e));}}
    static long bonus(Map<String,Long> before,Map<String,Long> after){return MilitaryChallenges.CATALOG.stream().filter(c->after.getOrDefault(c.id(),0L)==c.target()&&before.getOrDefault(c.id(),0L)<c.target()).mapToLong(MilitaryChallenges.Challenge::xp).sum();}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("admin-test");try(var store=new MilitaryProfileStore(root.resolve("profiles"))){
            var cat=ArmoryCatalog.base();var progress=new MilitaryProgressService(store,cat,n->1000,n->500);var port=new MilitaryMatchControllerTest.Port();var templates=root.resolve("templates");ArenaWorkspaceTest.fixture(templates,"one");ArenaWorkspaceTest.fixture(templates,"br");
            var maps=new ArenaSessionManager(new ArenaWorkspace(templates,root.resolve("work"),100000,new ArenaWorkspaceTest.Loader()),"field:arena",List.of(MilitaryMatchControllerTest.map("one",false),MilitaryMatchControllerTest.map("br",true)));var snapshots=new SurvivalSnapshotStore(root.resolve("survival"));
            var clock=Clock.fixed(Instant.parse("2026-11-27T12:00:00Z"),ZoneOffset.UTC);var file=root.resolve("admin.bin");
            var controller=new MilitaryMatchController(port,maps,snapshots,store,progress,cat,"field:arena",clock,new Random(7),2);
            UUID admin=UUID.randomUUID(),a=UUID.randomUUID(),b=UUID.randomUUID();var allowed=new HashSet<>(Set.of(admin));
            var svc=new MilitaryAdministration(file,allowed::contains,clock,controller,store);controller.recoverBoot();
            check(svc.view(admin).settings().equals(MilitaryAdministration.Settings.defaults()));check(svc.view(admin).maps().size()==2);check(svc.view(admin).available());check(svc.profile(admin,a).isEmpty());
            var policy=new GamesLobby.Policy(Set.of(GameCoordinator.Mode.MATCH_A_MORT),12,0);
            reject(SecurityException.class,()->svc.view(a));reject(SecurityException.class,()->svc.configure(a,0,policy,200));reject(SecurityException.class,()->svc.override(a,0,MilitaryEvents.Kind.DOUBLE_XP,Duration.ofHours(1)));reject(SecurityException.class,()->svc.clear(a,0));reject(SecurityException.class,()->svc.profile(a,b));reject(SecurityException.class,()->svc.stop(a,UUID.randomUUID()));check(!Files.exists(file));
            reject(IllegalArgumentException.class,()->svc.configure(admin,0,policy,501));reject(IllegalArgumentException.class,()->svc.override(admin,0,MilitaryEvents.Kind.DOUBLE_XP,Duration.ZERO));
            svc.configure(admin,0,policy,200);check(Files.exists(file));check(svc.policy().equals(policy));check(svc.view(admin).settings().revision()==1);check(!controller.canStartLegacy(Set.of(a)));
            reject(IllegalStateException.class,()->svc.configure(admin,0,policy,100));reject(IllegalStateException.class,()->controller.launch(MilitaryMatchControllerTest.br(a)));reject(IllegalStateException.class,()->controller.launch(MilitaryMatchControllerTest.domination(a,b)));check(snapshots.pending().isEmpty());
            var oneBot=new GamesLobby.Plan(MilitaryMatchControllerTest.arena(a,b).settings(),Set.of(a),List.of(new ArenaMatch.Fighter(a,ArenaMatch.Side.BLUE,false),new ArenaMatch.Fighter(b,ArenaMatch.Side.RED,true)),List.of(),true);
            reject(IllegalStateException.class,()->controller.launch(oneBot));
            svc.override(admin,1,MilitaryEvents.Kind.DOUBLE_XP,Duration.ofHours(1));check(svc.view(admin).event().orElseThrow().manual());check(svc.view(admin).settings().revision()==2);
            var id=controller.launch(MilitaryMatchControllerTest.arena(a,b));check(controller.matchEvent(id)==MilitaryEvents.Kind.DOUBLE_XP);check(svc.view(admin).active().orElseThrow().id().equals(id));reject(IllegalStateException.class,()->svc.stop(admin,UUID.randomUUID()));
            svc.configure(admin,2,policy,100);svc.clear(admin,3);check(svc.view(admin).event().isEmpty());
            controller.tick();controller.tick();check(controller.hit(UUID.randomUUID(),a,"field:arena",b,"field:arena","tacz:m4a1",100,false,3)==100);controller.tick();
            var afterFirst=svc.profile(admin,a).orElseThrow();var report=afterFirst.statistics().history().getLast();check(report.militaryXp()>0);check(report.weaponXp()==100);check(svc.view(admin).available());
            // Same match without the multiplier, same participants and rules: only base military XP changes.
            var second=controller.launch(MilitaryMatchControllerTest.arena(a,b));check(controller.matchEvent(second)==MilitaryEvents.Kind.NONE);controller.tick();controller.tick();check(controller.hit(UUID.randomUUID(),a,"field:arena",b,"field:arena","tacz:m4a1",100,false,3)==100);controller.tick();var normal=svc.profile(admin,a).orElseThrow().statistics().history().getLast();var afterSecond=svc.profile(admin,a).orElseThrow();check(report.militaryXp()-bonus(Map.of(),afterFirst.challenges().progress())==4*(normal.militaryXp()-bonus(afterFirst.challenges().progress(),afterSecond.challenges().progress())));check(normal.weaponXp()==100);
            var stopped=controller.launch(MilitaryMatchControllerTest.arena(a,b));controller.tick();controller.tick();svc.stop(admin,stopped);check(controller.available());check(snapshots.pending().isEmpty());check(port.inside.isEmpty());check(svc.profile(admin,a).orElseThrow().statistics().history().getLast().outcome()==MilitaryStatistics.Outcome.INTERRUPTED);
            svc.override(admin,4,MilitaryEvents.Kind.DOUBLE_WEAPON_XP,Duration.ofHours(2));var saved=svc.view(admin).settings();
            var reboot=new MilitaryMatchController(port,maps,snapshots,store,progress,cat,"field:arena",clock,new Random(7),2);var again=new MilitaryAdministration(file,allowed::contains,clock,reboot,store);check(again.view(admin).settings().equals(saved));check(reboot.currentEvent().orElseThrow().kind()==MilitaryEvents.Kind.DOUBLE_WEAPON_XP);reject(IllegalStateException.class,()->reboot.clearEvent(true));
            allowed.clear();reject(SecurityException.class,()->again.view(admin));allowed.add(admin);again.clear(admin,5);check(reboot.currentEvent().isEmpty());
            byte[] bytes=Files.readAllBytes(file);bytes[bytes.length-1]^=1;Files.write(file,bytes);var bad=new MilitaryMatchController(port,maps,snapshots,store,progress,cat,"field:arena",clock,new Random(7),2);reject(IOException.class,()->new MilitaryAdministration(file,allowed::contains,clock,bad,store));
        }finally{try(var files=Files.walk(root)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+checks+" checks (admin permissions, persistent settings, direct launch guard, frozen XP, stop and restart)");
    }
}
