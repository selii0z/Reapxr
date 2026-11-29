package fr.reapxr.games.core;

import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.io.IOException;
import static fr.reapxr.games.core.MapRotation.Variant.*;
import static fr.reapxr.games.core.ArenaDefinition.*;

/** Full lobby/controller/manifest regression with simulated world ports, not a Minecraft GameTest. */
public final class PvpTrialMapsTest {
    private static int checks;
    private static void check(boolean value) { if(!value)throw new AssertionError("check "+(checks+1)); checks++; }
    private static final String WORLD="reapxr_native_tests:pvp_trial";
    private static final class Port extends MilitaryMatchControllerTest.Port {
        ArenaDefinition map;
        int captures;
        @Override public byte[] capture(UUID id)throws IOException {captures++;return super.capture(id);}
        @Override public void configure(UUID id,GamesLobby.Plan plan,ArenaDefinition map){super.configure(id,plan,map);this.map=map;}
        @Override public Map<UUID,GasZone.Position> royaleSpawns(UUID id,GamesLobby.Plan plan,ArenaDefinition map){
            var positions=new LinkedHashMap<UUID,GasZone.Position>();
            for(int i=0;i<plan.royale().size();i++){
                var b=map.spawns().get(i);positions.put(plan.royale().get(i).id(),new GasZone.Position(b.x()+.5,b.z()+.5));
            }
            return positions;
        }
        @Override public MilitaryMatchController.Frame frame(UUID id){
            if(plan.settings().variant()==BR)return new MilitaryMatchController.Frame(List.of(),royaleSpawns(id,plan,map));
            var members=new ArrayList<PhysicalMatchFrame.Member>();var observations=new ArrayList<PhysicalMatchFrame.Observation>();
            int i=0;
            for(var f:plan.arena()){
                var kind=f.bot()?PhysicalMatchFrame.Kind.BOT:PhysicalMatchFrame.Kind.PLAYER;
                members.add(new PhysicalMatchFrame.Member(f.id(),f.id(),kind,BotBrain.Life.ALIVE,100,100,0));
                var b=map.spawns().get(i++);
                if(!f.bot()&&map.objectives().containsKey("A"))b=map.objectives().get("A").center();
                observations.add(new PhysicalMatchFrame.Observation(id,f.id(),WORLD,new BotBrain.Pos(b.x()+.5,b.y(),b.z()+.5)));
            }
            return PhysicalMatchFrame.project(id,WORLD,map,plan.settings().rules().objectives(),members,observations);
        }
    }
    private static boolean overlap(Bounds a,Bounds b){return a.min().x()<=b.max().x()&&b.min().x()<=a.max().x()&&a.min().z()<=b.max().z()&&b.min().z()<=a.max().z();}
    public static void main(String[] args)throws Exception {
        var definitions=PvpTrialMaps.definitions();check(definitions.size()==3);
        for(int i=0;i<definitions.size();i++){
            var map=definitions.get(i);check(map.spawns().size()==map.max());
            for(int j=i+1;j<definitions.size();j++)check(!overlap(map.bounds(),definitions.get(j).bounds()));
            for(var b:map.spawns()){
                check(map.bounds().contains(new Block(b.x(),b.y()-1,b.z()))&&map.bounds().contains(new Block(b.x(),b.y()+1,b.z())));
                check(!map.chests().contains(b)&&!map.stations().contains(b));
            }
        }
        Path root=Files.createTempDirectory("reapxr-pvp-trial");
        try(var store=new MilitaryProfileStore(root.resolve("profiles"))){
            var manifests=new ArenaManifestStore(root.resolve("manifests"));
            var templates=root.resolve("templates");var loader=new ArenaWorkspaceTest.Loader();
            for(var map:definitions){manifests.publish(map,null);check(manifests.find(map.id()).orElseThrow().equals(map));ArenaWorkspaceTest.fixture(templates,map.id());}
            var workspace=new ArenaWorkspace(templates,root.resolve("sessions"),100000,loader);
            var maps=new ArenaSessionManager(workspace,WORLD,manifests.list());
            var snapshots=new SurvivalSnapshotStore(root.resolve("survival"));
            var catalog=ArmoryCatalog.base();var progress=new MilitaryProgressService(store,catalog,n->1000,n->500);
            var port=new Port();var clock=Clock.fixed(Instant.parse("2026-11-28T12:00:00Z"),ZoneOffset.UTC);
            var controller=new MilitaryMatchController(port,maps,snapshots,store,progress,catalog,WORLD,clock,new Random(42),2);
            controller.recoverBoot();
            UUID p=UUID.randomUUID();var parties=new PartyRegistry();
            var lobby=new GamesLobby(parties,catalog,()->new GamesLobby.Policy(EnumSet.allOf(GameCoordinator.Mode.class),100,100),controller::catalog,p::equals,controller::available,controller);
            for(var variant:List.of(BR,DOMINATION,GRANDE_DOMINATION,TEAM,INDIVIDUAL)){
                var initial=lobby.open(p);var view=lobby.configure(p,initial.draft().token(),initial.draft().revision(),GamesLobby.Settings.quick(variant));
                var expected=definitions.stream().filter(m->m.variants().contains(variant)).findFirst().orElseThrow();
                check(view.compatibleMaps().equals(List.of(expected.id())));
                if(view.draft().settings().teamMatch())view=lobby.chooseSide(p,view.draft().token(),view.draft().revision(),ArenaMatch.Side.BLUE);
                check(view.canLaunch());UUID session=lobby.launch(p,view.draft().token(),view.draft().revision());
                check(controller.active().orElseThrow().phase()==GameCoordinator.Phase.INTRO);check(port.map.equals(expected));
                check(snapshots.read(p).orElseThrow().session().equals(session));check(port.inside.contains(p));
                check(!controller.available());check(!controller.reserveZombie(UUID.randomUUID(),Set.of(p)));
                check(!lobby.open(p).canLaunch());controller.tick();controller.tick();controller.tick();
                check(controller.active().orElseThrow().phase()==GameCoordinator.Phase.RUNNING);
                check(controller.physicalRoster(session).size()==view.draft().settings().fighters());
                check(controller.hud(p).isPresent());check(controller.hud(UUID.randomUUID()).isEmpty());
                if(variant==BR){check(port.br.size()==60);check(port.scores.isEmpty());}
                else {check(port.scores.size()==view.draft().settings().fighters());check(port.br.isEmpty());}
                controller.recover();check(controller.available());check(port.inside.isEmpty());check(snapshots.pending().isEmpty());check(loader.mounted.isEmpty());check(maps.idle());
                check(controller.hud(p).isEmpty());
            }
            // Same reservation protects the shared Zombies/PvP inventory and world lifecycle.
            UUID zombies=UUID.randomUUID();check(controller.reserveZombie(zombies,Set.of(p)));check(!lobby.open(p).canLaunch());
            controller.releaseZombie(zombies);check(controller.available());
            var view=lobby.open(p);int before=port.captures;
            // Failure in a partial native mount must not leave the player or the map reserved.
            loader.failLoad=true;
            try{lobby.launch(p,view.draft().token(),view.draft().revision());throw new AssertionError("Expected mount failure");}catch(IOException expected){check(true);}
            loader.failLoad=false;check(port.captures==before+1);check(controller.available());check(port.inside.isEmpty());check(snapshots.pending().isEmpty());check(loader.mounted.isEmpty());
            check(loader.loads==6);
        }finally{try(var files=Files.walk(root)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+checks+" checks (three PvP trial layouts, five variants, shared reservation and restoration)");
    }
}
