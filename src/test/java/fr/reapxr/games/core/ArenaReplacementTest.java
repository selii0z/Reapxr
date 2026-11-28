package fr.reapxr.games.core;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static fr.reapxr.games.core.ServerMatchLifecycle.LoginDisposition.*;

public final class ArenaReplacementTest {
    private static int checks;
    static void ok(boolean b){if(!b)throw new AssertionError("Replacement check "+(checks+1));checks++;}
    static class Port extends MilitaryMatchControllerTest.Port {
        final Map<UUID,UUID> replacements=new HashMap<>();int creates,removes;boolean enabled=true,failSpawn,failRemove,allowResume=true;
        @Override public boolean spawnReplacement(UUID session,UUID absent,UUID bot,ArenaMatch.Side side)throws IOException{
            creates++;if(!enabled)return false;ok(!absent.equals(bot));ok(replacements.putIfAbsent(absent,bot)==null);ok(side==ArenaMatch.Side.BLUE);inside.add(bot);if(failSpawn)throw new IOException("Partial spawn");return true;
        }
        @Override public void discardReplacement(UUID session,UUID absent,UUID bot)throws IOException{
            removes++;if(failRemove)throw new IOException("Cleanup failure");ok(replacements.remove(absent,bot)||!replacements.containsKey(absent));inside.remove(bot);kits.remove(bot);botLives.remove(bot);
        }
        @Override public boolean resume(UUID p,UUID id){return allowResume&&super.resume(p,id);}
        @Override public boolean restoreAndPersist(UUID p,byte[] b){ok(!replacements.containsKey(p));return super.restoreAndPersist(p,b);}
    }
    public static void main(String[] args)throws Exception{
        UUID a=UUID.randomUUID(),b=UUID.randomUUID(),proxy=UUID.randomUUID();
        for(var variant:ArenaMatch.Variant.values()){
            var rules=ArenaMatch.Rules.standard(variant);var blue=rules.individual()?null:ArenaMatch.Side.BLUE;var red=rules.individual()?null:ArenaMatch.Side.RED;
            var m=new ArenaMatch(rules,List.of(new ArenaMatch.Fighter(a,blue,false),new ArenaMatch.Fighter(b,red,false)));m.start();m.damage(b,a,30,false);m.addReplacement(a,proxy);ok(m.suspended(a));ok(m.replacement(proxy));ok(m.scores().size()==3);ok(m.damage(b,a,100,false).dealt()==0);ok(m.damage(a,b,100,false).dealt()==0);ok(m.damage(proxy,b,25,false).dealt()==25);
            m.removeReplacement(b,proxy);ok(m.replacement(proxy));m.removeReplacement(a,proxy);ok(!m.contains(proxy));ok(!m.suspended(a));ok(m.scores().stream().filter(s->s.fighter().id().equals(a)).findFirst().orElseThrow().health()==70);
            var kill=m.damage(a,b,100,false);ok(kill.killed());ok(!kill.assists().contains(proxy));ok(m.scores().stream().filter(s->s.fighter().id().equals(a)).findFirst().orElseThrow().kills()==1);
        }
        Path root=Files.createTempDirectory("replacement-integration");try(var store=new MilitaryProfileStore(root.resolve("profiles"))){
            var cat=ArmoryCatalog.base();var service=new MilitaryProgressService(store,cat,n->1000,n->500);var p=new Port();var templates=root.resolve("templates");ArenaWorkspaceTest.fixture(templates,"one");
            var maps=new ArenaSessionManager(new ArenaWorkspace(templates,root.resolve("work"),100000,new ArenaWorkspaceTest.Loader()),"field:arena",List.of(MilitaryMatchControllerTest.map("one",false)));var snapshots=new SurvivalSnapshotStore(root.resolve("survival"));
            var c=new MilitaryMatchController(p,maps,snapshots,store,service,cat,"field:arena",Clock.systemUTC(),new Random(17),1);c.recoverBoot();
            var base=MilitaryMatchControllerTest.arena(a,b);var settings=new GamesLobby.Settings(MapRotation.Variant.TEAM,GamesLobby.Preset.CUSTOM,2,0,BotDifficulty.NORMAL,true,ArenaMatch.Rules.standard(ArenaMatch.Variant.TEAM),Set.of(),true,true,true);var plan=new GamesLobby.Plan(settings,base.humans(),base.arena(),List.of(),true);
            UUID session=c.launch(plan);c.tick();int equips=p.equipCalls;long xp=store.read(a).orElseThrow().active().militaryXp();c.disconnect(a);UUID bot=c.replacementIdentity(session,a).orElseThrow();ok(!c.shot(bot,"field:arena","tacz:m4a1"));p.enableBotPort=true;c.tick();ok(p.creates==1);ok(p.equipCalls==equips+1);ok(p.botActions>0);ok(c.scoped(bot,"minecraft:overworld"));ok(c.shot(bot,"field:arena","tacz:m4a1"));ok(c.hit(UUID.randomUUID(),bot,"field:arena",b,"field:arena","tacz:m4a1",100,false,1)==100);ok(store.read(a).orElseThrow().active().militaryXp()==xp);ok(store.read(bot).isEmpty());ok(c.hud(a).isEmpty());ok(c.hud(b).orElseThrow().view().scoreboard().stream().anyMatch(s->s.id().equals(bot)&&s.bot()&&s.kills()==1));
            p.allowResume=false;ok(c.login(a)==BLOCKED);ok(c.shot(bot,"field:arena","tacz:m4a1"));p.allowResume=true;ok(c.login(a)==RESUMED);ok(p.replacements.isEmpty());ok(p.equipCalls==equips+1);ok(!c.scoped(bot,"minecraft:overworld"));ok(!c.shot(bot,"field:arena","tacz:m4a1"));ok(c.shot(a,"field:arena","tacz:m4a1"));ok(c.hud(a).orElseThrow().view().kills()==0);ok(c.hud(a).orElseThrow().view().blue()==1);c.disconnect(a);c.tick();UUID bot2=c.replacementIdentity(session,a).orElseThrow();ok(!bot.equals(bot2));ok(p.creates==2);c.recover();ok(p.replacements.isEmpty());ok(c.available());ok(snapshots.pending().isEmpty());
            p.enableBotPort=false;session=c.launch(plan);c.tick();p.enabled=false;c.disconnect(a);c.tick();int creates=p.creates;c.tick();ok(p.creates==creates);ok(c.replacementIdentity(session,a).isPresent());ok(!c.shot(c.replacementIdentity(session,a).orElseThrow(),"field:arena","tacz:m4a1"));ok(c.login(a)==RESUMED);c.recover();p.enabled=true;
            session=c.launch(plan);c.tick();c.disconnect(a);p.failSpawn=true;try{c.tick();throw new AssertionError("Expected spawn failure");}catch(IOException expected){ok(c.faulty());}ok(snapshots.read(a).isPresent());p.failSpawn=false;p.failRemove=true;try{c.recover();throw new AssertionError("Expected cleanup failure");}catch(IOException expected){ok(c.faulty());}ok(snapshots.read(a).isPresent());p.failRemove=false;c.recover();ok(c.available());ok(p.replacements.isEmpty());ok(snapshots.pending().isEmpty());
            session=c.launch(plan);c.tick();c.disconnect(a);c.tick();UUID finalBot=c.replacementIdentity(session,a).orElseThrow();ok(c.hit(UUID.randomUUID(),b,"field:arena",finalBot,"field:arena","tacz:m4a1",100,false,1)==100);ok(store.read(finalBot).isEmpty());ok(store.read(b).orElseThrow().active().militaryXp()>0);c.recover();ok(c.available());
        }finally{try(var files=Files.walk(root)){for(var f:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}}
        System.out.println("PASS: "+checks+" checks (dynamic arena replacement, AI, combat, isolated progression, resume and recovery)");
    }
}
