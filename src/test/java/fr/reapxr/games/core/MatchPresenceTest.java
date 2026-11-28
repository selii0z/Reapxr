package fr.reapxr.games.core;

import java.nio.file.*;
import java.time.*;
import java.util.*;
import static fr.reapxr.games.core.ServerMatchLifecycle.LoginDisposition.*;

public final class MatchPresenceTest {
    private static int checks;
    static void ok(boolean b){if(!b)throw new AssertionError("Presence check "+(checks+1));checks++;}
    public static void main(String[] args)throws Exception{
        UUID a=UUID.randomUUID(),b=UUID.randomUUID(),other=UUID.randomUUID();
        var p=new MatchPresence(Set.of(a,b));
        ok(!p.disconnect(other));ok(p.hasConnected(Set.of()));ok(!p.waiting(Set.of()));
        ok(p.disconnect(a));ok(p.offline(a));ok(!p.offline(b));ok(p.waiting(Set.of()));
        for(int i=0;i<MatchPresence.GRACE_TICKS-1;i++)p.advance();
        ok(p.expired(Set.of()).isEmpty());ok(!p.disconnect(a));p.advance();ok(p.expired(Set.of()).equals(List.of(a)));
        ok(p.expired(Set.of(a)).isEmpty());ok(!p.waiting(Set.of(a)));p.reconnect(a);ok(!p.offline(a));ok(p.expired(Set.of()).isEmpty());
        ok(p.disconnect(a));ok(p.expired(Set.of()).isEmpty());ok(p.disconnect(b));ok(!p.hasConnected(Set.of()));p.reconnect(b);ok(p.hasConnected(Set.of()));ok(!p.hasConnected(Set.of(b)));
        Path root=Files.createTempDirectory("presence-integration");
        try(var store=new MilitaryProfileStore(root.resolve("profiles"))){
            var cat=ArmoryCatalog.base();var service=new MilitaryProgressService(store,cat,n->1000,n->500);
            var port=new MilitaryMatchControllerTest.Port();var templates=root.resolve("templates");ArenaWorkspaceTest.fixture(templates,"one");
            var maps=new ArenaSessionManager(new ArenaWorkspace(templates,root.resolve("work"),100000,new ArenaWorkspaceTest.Loader()),"field:arena",List.of(MilitaryMatchControllerTest.map("one",false)));
            var snapshots=new SurvivalSnapshotStore(root.resolve("survival"));
            var c=new MilitaryMatchController(port,maps,snapshots,store,service,cat,"field:arena",Clock.systemUTC(),new Random(17),2);
            c.recoverBoot();UUID session=c.launch(MilitaryMatchControllerTest.arena(a,b));
            c.disconnect(a);for(int i=0;i<10;i++)c.tick();ok(port.starts==0);ok(c.classWindow(a).isEmpty());ok(c.classWindow(b).isPresent());
            ok(c.login(a)==RESUMED);c.tick();c.tick();ok(port.starts==1);ok(c.hud(a).isPresent());
            int equips=port.equipCalls;c.disconnect(a);UUID proxy=c.replacementIdentity(session,a).orElseThrow();ok(!proxy.equals(a)&&!proxy.equals(b));ok(c.replacementIdentity(session,b).isEmpty());ok(c.replacementIdentity(UUID.randomUUID(),a).isEmpty());c.disconnect(a);ok(c.replacementIdentity(session,a).orElseThrow().equals(proxy));ok(!c.shot(proxy,"field:arena","tacz:m4a1"));ok(c.hud(a).isEmpty());ok(c.arenaPerks(session,a,"field:arena").isEmpty());ok(!c.shot(a,"field:arena","tacz:m4a1"));
            ok(c.hit(UUID.randomUUID(),a,"field:arena",b,"field:arena","tacz:m4a1",100,false,1)==0);
            ok(c.hit(UUID.randomUUID(),b,"field:arena",a,"field:arena","tacz:m4a1",100,false,1)==0);
            ok(snapshots.read(a).isPresent());c.tick();ok(c.login(a)==RESUMED);ok(c.replacementIdentity(session,a).isEmpty());ok(port.equipCalls==equips);ok(c.shot(a,"field:arena","tacz:m4a1"));
            c.disconnect(a);c.disconnect(b);port.deferredRestore.add(a);port.deferredRestore.add(b);c.tick();ok(c.available());ok(snapshots.pending().size()==2);
            ok(c.login(a)==BLOCKED);port.deferredRestore.clear();ok(c.login(a)==NORMAL);ok(c.login(b)==NORMAL);ok(snapshots.pending().isEmpty());
            // Expiration during intro: other player can enter without equipping the absent one.
            session=c.launch(MilitaryMatchControllerTest.arena(a,b));c.disconnect(a);port.deferredRestore.add(a);equips=port.equipCalls;
            for(int i=0;i<MatchPresence.GRACE_TICKS-1;i++)c.tick();ok(c.active().isPresent());ok(port.equipCalls==equips);c.tick();c.tick();ok(port.equipCalls==equips+1);ok(c.hud(a).isEmpty());
            ok(c.login(a)==BLOCKED);port.deferredRestore.clear();ok(c.login(a)==NORMAL);ok(snapshots.read(a).isEmpty());ok(!c.scoped(a,"minecraft:overworld"));c.recover();ok(c.available());ok(snapshots.pending().isEmpty());
            ok(store.read(a).orElseThrow().active()==null);ok(store.read(b).orElseThrow().active()==null);
            // Running timeout with a dead player: no offline respawn or new kit, even if port has a spawn.
            var base=MilitaryMatchControllerTest.arena(a,b);var settings=new GamesLobby.Settings(MapRotation.Variant.TEAM,GamesLobby.Preset.CUSTOM,2,0,BotDifficulty.NORMAL,true,ArenaMatch.Rules.standard(ArenaMatch.Variant.TEAM),Set.of(),true,true,true);
            session=c.launch(new GamesLobby.Plan(settings,base.humans(),base.arena(),List.of(),true));c.tick();c.tick();
            ok(c.hit(UUID.randomUUID(),b,"field:arena",a,"field:arena","tacz:m4a1",100,false,1)==100);
            c.disconnect(a);port.deferredRestore.add(a);port.enableBotPort=true;equips=port.equipCalls;int spawns=port.respawns;
            for(int i=0;i<MatchPresence.GRACE_TICKS;i++)c.tick();
            ok(c.active().isPresent());ok(port.equipCalls==equips);ok(port.respawns==spawns);ok(c.hud(a).isEmpty());ok(snapshots.read(a).isPresent());
            ok(c.login(a)==BLOCKED);port.deferredRestore.clear();ok(c.login(a)==NORMAL);ok(!c.scoped(a,"minecraft:overworld"));c.recover();ok(c.available());ok(snapshots.pending().isEmpty());

        }finally{try(var files=Files.walk(root)){for(var f:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}}
        System.out.println("PASS: "+checks+" checks (reconnect grace, offline admission, no stale combat, pending restoration and intro expiry)");
    }
}
