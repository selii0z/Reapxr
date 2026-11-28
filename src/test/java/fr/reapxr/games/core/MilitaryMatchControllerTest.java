package fr.reapxr.games.core;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static fr.reapxr.games.core.ArenaDefinition.*;
import static fr.reapxr.games.core.MapRotation.Variant.*;
public final class MilitaryMatchControllerTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static class Port implements MilitaryMatchController.Port {
        final Map<UUID,HumanLifeProjection> humanLives=new HashMap<>();
        public void projectHumanLife(HumanLifeProjection life){humanLives.put(life.fighter(),life);}
        int scavenges; UUID scavenger; String scavengedGun;
        public void scavengeAmmo(ArenaPerkProjection perk,String gun){scavenges++;scavenger=perk.fighter();scavengedGun=gun;}
        final Map<UUID,MatchLoadouts.Kit> kits=new HashMap<>(); int equipCalls; boolean failEquip;
        boolean brReach,brFail;int brGrants;
        boolean allowArenaAction,failArenaAction;final List<ArenaEffects.Command> arenaCommands=new ArrayList<>();
        final List<SpatialCombatCues.Cue> spatialCues=new ArrayList<>();
        public void arenaCues(UUID session,List<SpatialCombatCues.Cue> cues){spatialCues.addAll(cues);}
        public boolean arenaActionAllowed(UUID session,UUID actor,GamesWire.ArenaActionKind kind,ArenaEffects.WorldAction action,KillstreakTracker.Bonus bonus){return allowArenaAction&&inside.contains(actor);}
        public void launchArenaCommand(UUID session,ArenaEffects.Command command)throws IOException{if(failArenaAction)throw new IOException("command failed");arenaCommands.add(command);}
        final Map<UUID,BotMatchRuntime.LifeProjection> botLives=new HashMap<>();
        public void projectBotLife(UUID s,UUID b,BotMatchRuntime.LifeProjection l){botLives.put(b,l);}

        public boolean verifyRoyalePing(UUID session,UUID actor,RoyaleTactics.Kind kind,Block location){return brReach;}
        public boolean royaleReach(UUID session,UUID actor,Block location){return brReach;}
        public boolean royaleCanDeliver(UUID session,UUID actor,RoyaleInteractions.Reward reward){return true;}
        public void royaleDeliver(UUID session,UUID actor,RoyaleInteractions.Reward reward)throws IOException{if(brFail)throw new IOException("BR delivery failure");brGrants++;}
        public void equipLife(UUID id,UUID fighter,MatchLoadouts.Kit kit)throws IOException{if(failEquip)throw new IOException("equip failure");kits.put(fighter,kit);equipCalls++;}
        final Set<UUID> inside=new HashSet<>(); boolean legacy, failEnter, failCleanup; final Set<UUID> deferredRestore=new HashSet<>(); int starts, ticks, botActions, respawns; boolean enableBotPort; List<ArenaMatch.Score> scores=List.of(); List<RoyaleMatch.View> br=List.of(); GamesLobby.Plan plan;
        public boolean legacyGameActive(){return legacy;}
        UUID failCapture; int quiesces; boolean failQuiesce;
        public byte[] capture(UUID p)throws IOException{if(p.equals(failCapture))throw new IOException("capture");return p.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);}
        public void quiesce(UUID id)throws IOException{quiesces++;if(failQuiesce)throw new IOException("quiesce");}
        public void configure(UUID id,GamesLobby.Plan p,ArenaDefinition m){plan=p;}
        public void prepare(GameCoordinator.Session s){}
        public void enter(UUID p,UUID id)throws IOException{inside.add(p);if(failEnter)throw new IOException("enter");}
        public boolean restoreAndPersist(UUID p,byte[] b){check(Arrays.equals(p.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8),b));inside.remove(p);return !deferredRestore.contains(p);}
        public void cleanup(UUID id)throws IOException{if(failCleanup)throw new IOException("cleanup");check(inside.isEmpty());}
        public void cleanupOrphans(){}
        public boolean resume(UUID p,UUID id){inside.add(p);return true;}
        public void depart(UUID p,UUID id){}
        public boolean running(){return true;} public boolean alive(UUID p){return true;}
        public MilitaryCombatEvents.Gun gunForHit(UUID p,String gun){return new MilitaryCombatEvents.Gun(gun,true,true,false);}
        public boolean defending(UUID a,UUID b){return false;} public void notices(List<MilitaryCombatEvents.Notice> n){}
        public Map<UUID,GasZone.Position> royaleSpawns(UUID id,GamesLobby.Plan p,ArenaDefinition m){var out=new HashMap<UUID,GasZone.Position>();int i=0;for(var f:p.royale())out.put(f.id(),new GasZone.Position(1010+10*i++,2010));return out;}
        public MilitaryMatchController.Frame frame(UUID id){return new MilitaryMatchController.Frame(plan.settings().variant()==DOMINATION?List.of(Set.of(plan.arena().getFirst().id()),Set.of(),Set.of()):List.of(),Map.of());}
        public Optional<BotMatchRuntime.Senses> observeBot(UUID session,UUID bot,long tick){return enableBotPort?Optional.of(new BotMatchRuntime.Senses(new BotBrain.Pos(0,0,0),0,20,false,false,List.of(),List.of(),List.of())):Optional.empty();}
        public void executeBot(UUID session,BotScheduler.Plan action){check(botLives.get(action.bot()).canFight());check(enableBotPort);check(action.decision().action()==BotBrain.Action.RELOAD);botActions++;}
        public List<SafeSpawnSelector.Candidate> spawnCandidates(UUID session,UUID fighter){return enableBotPort?List.of(new SafeSpawnSelector.Candidate("safe",50,false,true,false)):List.of();}
        public boolean placeRespawn(UUID session,UUID fighter,String candidate){check(candidate.equals("safe"));respawns++;return true;}
        public void onStart(UUID id){starts++;} public void onTick(UUID id,List<ArenaMatch.Score> a,List<RoyaleMatch.View> r){ticks++;scores=a;br=r;}
    }
    static ArenaDefinition map(String id,boolean br){var spawns=new ArrayList<Block>();for(int i=0;i<16;i++)spawns.add(new Block(1010+i*10,10,2010));return new ArenaDefinition(id,br?Set.of(BR):Set.of(TEAM,DOMINATION),2,br?16:12,new Bounds(new Block(1000,0,2000),new Block(1500,100,2500)),spawns,br?Map.of():Map.of("A",new Zone(new Block(1100,10,2100),5),"B",new Zone(new Block(1200,10,2200),5),"C",new Zone(new Block(1300,10,2300),5)),br?Set.of(new Block(1050,10,2050)):Set.of(),br?Set.of(new Block(1051,10,2050)):Set.of(),Set.of());}
    static GamesLobby.Plan arena(UUID p,UUID q){var settings=new GamesLobby.Settings(TEAM,GamesLobby.Preset.CUSTOM,2,0,BotDifficulty.NORMAL,true,new ArenaMatch.Rules(ArenaMatch.Variant.TEAM,1,6000,100,false,100),Set.of(),true,true,true);return new GamesLobby.Plan(settings,Set.of(p,q),List.of(new ArenaMatch.Fighter(p,ArenaMatch.Side.BLUE,false),new ArenaMatch.Fighter(q,ArenaMatch.Side.RED,false)),List.of(),true);}
    static GamesLobby.Plan domination(UUID p,UUID q){var a=arena(p,q);var s=new GamesLobby.Settings(DOMINATION,GamesLobby.Preset.CUSTOM,2,0,BotDifficulty.NORMAL,true,ArenaMatch.Rules.standard(ArenaMatch.Variant.DOMINATION),Set.of(),true,true,true);return new GamesLobby.Plan(s,a.humans(),a.arena(),List.of(),true);}
    static GamesLobby.Plan br(UUID p){var s=new GamesLobby.Settings(BR,GamesLobby.Preset.CUSTOM,16,1,BotDifficulty.NORMAL,true,null,Set.of(),true,true,true);var fs=new ArrayList<RoyaleMatch.Fighter>();fs.add(new RoyaleMatch.Fighter(p,0,false));for(int i=1;i<16;i++)fs.add(new RoyaleMatch.Fighter(UUID.randomUUID(),i,true));return new GamesLobby.Plan(s,Set.of(p),List.of(),fs,true);}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("military-controller");try(var store=new MilitaryProfileStore(root.resolve("profiles"))){
            var cat=ArmoryCatalog.base();var service=new MilitaryProgressService(store,cat,n->1000,n->500);var port=new Port();var loader=new ArenaWorkspaceTest.Loader();var templates=root.resolve("templates");ArenaWorkspaceTest.fixture(templates,"one");ArenaWorkspaceTest.fixture(templates,"br");
            var maps=new ArenaSessionManager(new ArenaWorkspace(templates,root.resolve("work"),100000,loader),"field:arena",List.of(map("one",false),map("br",true)));var snapshots=new SurvivalSnapshotStore(root.resolve("survival"));
            var c=new MilitaryMatchController(port,maps,snapshots,store,service,cat,"field:arena",Clock.fixed(Instant.parse("2026-11-27T12:00:00Z"),ZoneOffset.UTC),new Random(7),2);
            UUID p=UUID.randomUUID(),q=UUID.randomUUID();check(!c.available());check(c.equipmentState(p,null,"minecraft:overworld")==EquipmentIsolation.State.LOCKED);c.recoverBoot();check(c.available());check(c.equipmentState(p,null,"minecraft:overworld")==EquipmentIsolation.State.NORMAL);check(c.equipmentState(p,null,"field:arena")==EquipmentIsolation.State.LOCKED);port.legacy=true;check(!c.available());port.legacy=false;
            UUID id=c.launch(arena(p,q));check(!c.available());check(c.active().orElseThrow().phase()==GameCoordinator.Phase.INTRO);check(port.inside.size()==2);check(snapshots.pending().size()==2);check(c.equipmentState(p,id,"field:arena")==EquipmentIsolation.State.LOCKED);check(c.equipmentState(p,null,"minecraft:overworld")==EquipmentIsolation.State.LOCKED);check(!c.shot(p,"field:arena","tacz:m4a1"));c.tick();check(port.starts==0);check(c.arenaPerks(id,p,"field:arena").isEmpty());c.tick();check(port.starts==1);check(c.equipmentState(p,id,"field:arena")==EquipmentIsolation.State.MATCH);check(c.equipmentState(q,id,"field:arena")==EquipmentIsolation.State.MATCH);check(c.equipmentState(p,null,"field:arena")==EquipmentIsolation.State.LOCKED);check(c.equipmentState(p,UUID.randomUUID(),"field:arena")==EquipmentIsolation.State.LOCKED);check(c.equipmentState(p,id,"minecraft:overworld")==EquipmentIsolation.State.LOCKED);check(c.equipmentState(UUID.randomUUID(),id,"field:arena")==EquipmentIsolation.State.LOCKED);check(c.equipmentState(UUID.randomUUID(),null,"minecraft:overworld")==EquipmentIsolation.State.NORMAL);check(c.physicalRoster(id).size()==2);check(c.physicalRoster(id).stream().allMatch(m->m.kind()==PhysicalMatchFrame.Kind.PLAYER&&m.health()==100));check(c.arenaPerks(id,p,"field:arena").isPresent());check(c.arenaPerks(id,p,"minecraft:overworld").isEmpty());check(c.arenaPerks(UUID.randomUUID(),p,"field:arena").isEmpty());check(c.arenaPerks(id,UUID.randomUUID(),"field:arena").isEmpty());check(c.active().orElseThrow().phase()==GameCoordinator.Phase.RUNNING);check(store.read(p).orElseThrow().active().id().equals(id));
            check(c.shot(p,"field:arena","tacz:m4a1"));check(c.hit(UUID.randomUUID(),p,"field:arena",q,"field:arena","tacz:m4a1",100,true,1)==100);check(port.scavenges==0);check(c.equipmentState(p,id,"field:arena")==EquipmentIsolation.State.LOCKED);check(c.equipmentState(q,id,"field:arena")==EquipmentIsolation.State.LOCKED);c.tick();check(c.available());check(c.equipmentState(p,null,"minecraft:overworld")==EquipmentIsolation.State.NORMAL);check(port.inside.isEmpty());check(snapshots.pending().isEmpty());check(loader.mounted.isEmpty());var profile=store.read(p).orElseThrow();check(profile.active()==null);check(profile.statistics().global().wins()==1);check(profile.statistics().global().counts().kills()==1);check(store.read(q).orElseThrow().statistics().global().losses()==1);
            id=c.launch(arena(p,q));check(c.leave(id,q));check(!c.scoped(q,"minecraft:overworld"));c.tick();c.tick();check(c.leave(id,p));check(c.available());check(store.read(p).orElseThrow().active()==null);check(store.read(q).orElseThrow().statistics().global().left()==1);
            // Capture failure before configure must release the session without native cleanup.
            int quietBefore=port.quiesces;port.failCapture=List.of(p,q).stream().max(UUID::compareTo).orElseThrow();
            try{c.launch(arena(p,q));throw new AssertionError("Expected capture failure");}catch(IOException expected){check(expected.getSuppressed().length==0);check(c.available());check(snapshots.pending().isEmpty());check(loader.mounted.isEmpty());check(port.inside.isEmpty());check(port.quiesces==quietBefore);}
            port.failCapture=null;
            id=c.launch(arena(p,q));c.tick();c.tick();port.failQuiesce=true;
            try{c.recover();throw new AssertionError("Expected quiesce failure");}catch(IOException expected){check(c.faulty());check(c.active().isPresent());check(snapshots.pending().size()==2);check(port.inside.size()==2);check(!maps.active().orElseThrow().running());check(c.equipmentState(p,id,"field:arena")==EquipmentIsolation.State.LOCKED);check(c.equipmentState(p,null,"minecraft:overworld")==EquipmentIsolation.State.LOCKED);check(!c.shot(p,"field:arena","tacz:m4a1"));}
            port.failQuiesce=false;c.recover();check(c.available());check(port.inside.isEmpty());check(snapshots.pending().isEmpty());
            port.failEnter=true;try{c.launch(arena(p,q));throw new AssertionError("Expected failure");}catch(IOException expected){check(c.available());check(snapshots.pending().isEmpty());check(port.inside.isEmpty());}port.failEnter=false;
            id=c.launch(arena(p,q));c.tick();c.tick();port.failCleanup=true;check(c.hit(UUID.randomUUID(),p,"field:arena",q,"field:arena","tacz:m4a1",100,true,3)==100);try{c.tick();throw new AssertionError("Expected cleanup failure");}catch(IOException expected){check(c.faulty());check(!c.available());check(c.active().isPresent());}long wins=store.read(p).orElseThrow().statistics().global().wins();port.failCleanup=false;c.recover();check(c.available());check(store.read(p).orElseThrow().statistics().global().wins()==wins);check(snapshots.pending().isEmpty());
            id=c.launch(br(p));c.tick();c.tick();c.tick();check(port.br.size()==16);check(c.equipped(id,p).orElseThrow().royaleStarter());check(c.arenaPerks(id,p,"field:arena").isEmpty());check(port.kits.get(p).guns().size()==1);check(port.kits.get(p).allows("tacz:glock_17"));check(port.kits.get(p).bonuses().isEmpty());check(port.br.getFirst().fighter().id().equals(p));
            var pingBlock=new Block(1050,10,2050);check(!c.royalePing(id,p,RoyaleTactics.Kind.DESTINATION,pingBlock));port.brReach=true;
            check(!c.royalePing(UUID.randomUUID(),p,RoyaleTactics.Kind.DESTINATION,pingBlock));check(!c.royalePing(id,q,RoyaleTactics.Kind.DESTINATION,pingBlock));
            check(c.royalePing(id,p,RoyaleTactics.Kind.DESTINATION,pingBlock));check(c.royaleTactics(id,p).orElseThrow().pings().size()==1);check(c.royaleTactics(id,q).isEmpty());
            port.brReach=false;check(c.leave(id,p));check(c.available());check(store.read(p).orElseThrow().active()==null);check(snapshots.pending().isEmpty());
            // BR actions are accepted only in the current running session and only once per chest.
            id=c.launch(br(p));var chest=new Block(1050,10,2050);check(!c.openRoyaleChest(id,p,chest));c.tick();c.tick();check(c.royaleChests(id).contains(chest));check(!c.openRoyaleChest(UUID.randomUUID(),p,chest));check(!c.openRoyaleChest(id,p,chest));port.brReach=true;check(c.openRoyaleChest(id,p,chest));check(port.brGrants==1);check(!c.openRoyaleChest(id,p,chest));c.tick();check(port.br.getFirst().cash()>0);c.recover();check(c.available());
            id=c.launch(br(p));c.tick();c.tick();port.brFail=true;try{c.openRoyaleChest(id,p,chest);throw new AssertionError("Expected BR delivery failure");}catch(IOException expected){check(c.faulty());check(!c.available());check(!c.openRoyaleChest(id,p,chest));}port.brFail=false;port.brReach=false;c.recover();check(c.available());check(snapshots.pending().isEmpty());
            id=c.launch(domination(p,q));c.tick();c.tick();for(int i=0;i<220;i++)c.tick();check(port.scores.getFirst().captures()==1);c.recover();check(c.available());check(store.read(p).orElseThrow().statistics().mode(MilitaryChallenges.Mode.DOMINATION).counts().get(MilitaryStatistics.Metric.CAPTURES)==1);
            port.enableBotPort=true;var base=arena(p,q);var rules=new ArenaMatch.Rules(ArenaMatch.Variant.TEAM,100,6000,100,false,100);
            var settings=new GamesLobby.Settings(TEAM,GamesLobby.Preset.CUSTOM,2,0,BotDifficulty.NORMAL,true,rules,Set.of(),true,true,true);
            var botPlan=new GamesLobby.Plan(settings,Set.of(p),List.of(base.arena().getFirst(),new ArenaMatch.Fighter(q,ArenaMatch.Side.RED,true)),List.of(),true);
            id=c.launch(botPlan);c.tick();check(port.botActions==0);c.tick();c.tick();check(port.botActions==1);
            check(c.arenaPerks(id,p,"field:arena").orElseThrow().scavenges());UUID scavengerBullet=UUID.randomUUID();check(c.hit(scavengerBullet,p,"field:arena",q,"field:arena","tacz:m4a1",100,false,100)==100);check(port.scavenges==1&&p.equals(port.scavenger)&&"tacz:m4a1".equals(port.scavengedGun));check(c.hit(scavengerBullet,p,"field:arena",q,"field:arena","tacz:m4a1",100,false,100)==0);check(port.scavenges==1);check(!port.botLives.get(q).canFight());check(c.physicalRoster(id).stream().anyMatch(m->m.fighter().equals(q)&&m.kind()==PhysicalMatchFrame.Kind.BOT&&!m.active()));
            for(int i=0;i<59;i++)c.tick();check(port.respawns==0);check(port.botActions==1);check(!port.botLives.get(q).canFight());c.tick();check(port.respawns==1);check(port.botLives.get(q).canFight());check(port.scores.stream().anyMatch(x->x.fighter().id().equals(q)&&x.health()==100));check(c.hit(UUID.randomUUID(),p,"field:arena",q,"field:arena","tacz:m4a1",100,false,200)==0);c.recover();check(c.available());port.enableBotPort=false;
            // Full class lifecycle: a real persisted profile, selected preset, rejected live change, then respawn.
            UUID a=UUID.randomUUID(),b=UUID.randomUUID();var dt=LocalDate.of(2026,11,27);service.loadOrCreate(a,dt,19);
            long seedMatch=store.allocateMatch();UUID seedId=UUID.randomUUID();service.start(a,seedMatch,seedId,MilitaryChallenges.Mode.DEATHMATCH,"one",true,dt);
            service.apply(a,seedMatch,seedId,new MilitaryProgressService.Event(1,dt,Map.of(),Map.of(),50000,List.of(new MilitaryProgressService.WeaponAward("tacz:m4a1",25000,Map.of()))));
            service.finish(new MilitaryStatistics.Report(seedMatch,seedId,a,MilitaryChallenges.Mode.DEATHMATCH,"one",Instant.now(),0,MilitaryStatistics.Outcome.INTERRUPTED,true,OptionalInt.empty(),MilitaryStatistics.Counts.empty(),0,Map.of(),0,0));
            var arm=MilitaryArmory.restore(cat,store.read(a).orElseThrow().armory());var preset=arm.presets().getFirst();var accessory=arm.unlockedAccessories("tacz:m4a1").stream().sorted().findFirst().orElseThrow();
            var custom=new MilitaryArmory.Loadout("Test perso",new MilitaryArmory.GunChoice("tacz:m4a1",List.of(accessory)),preset.secondary(),new MilitaryEquipment.Perks(Set.of(MilitaryEquipment.Perk.MARATHON,MilitaryEquipment.Perk.REGENERATION,MilitaryEquipment.Perk.DETERMINATION)),MilitaryEquipment.Offensive.FRAG,MilitaryEquipment.Tactical.FLASH,Set.of(KillstreakTracker.Bonus.RECON,KillstreakTracker.Bonus.JAMMER));
            service.saveClass(a,0,custom);var pa=arena(a,b);var plan2=new GamesLobby.Plan(settings,pa.humans(),pa.arena(),List.of(),true);
            id=c.launch(plan2);c.selectClass(id,a,new MatchLoadouts.Selection(true,0));try{c.selectClass(id,b,new MatchLoadouts.Selection(true,0));throw new AssertionError("locked class");}catch(IllegalStateException expected){check(true);}
            c.tick();c.tick();check(c.equipped(id,a).orElseThrow().name().equals("Test perso"));check(port.kits.get(a).guns().getFirst().attachments().equals(List.of(accessory)));check(port.kits.get(a).determination());var projected=c.arenaPerks(id,a,"field:arena").orElseThrow();check(projected.life()==0&&projected.infiniteSprint()&&projected.regenDelayTicks()==60);check(c.effects(id).offensiveReady(a));
            try{c.selectClass(id,a,new MatchLoadouts.Selection(false,1));throw new AssertionError("live selection");}catch(IllegalStateException expected){check(true);}
            check(!c.shot(a,"field:arena","tacz:m700"));check(c.hit(UUID.randomUUID(),a,"field:arena",b,"field:arena","tacz:m700",100,false,1)==0);
            check(c.hit(UUID.randomUUID(),b,"field:arena",a,"field:arena","tacz:m4a1",100,false,1)==100);check(c.arenaPerks(id,a,"field:arena").isEmpty());check(c.equipmentState(a,id,"field:arena")==EquipmentIsolation.State.LOCKED);check(c.equipmentState(b,id,"field:arena")==EquipmentIsolation.State.MATCH);c.selectClass(id,a,new MatchLoadouts.Selection(false,1));port.enableBotPort=true;int before=port.equipCalls;
            for(int i=0;i<60;i++)c.tick();check(port.equipCalls==before+1);check(c.equipmentState(a,id,"field:arena")==EquipmentIsolation.State.MATCH);check(c.arenaPerks(id,a,"field:arena").orElseThrow().life()==1);check(c.equipped(id,a).orElseThrow().allows("tacz:hk_mp5a5"));check(!c.shot(a,"field:arena","tacz:m4a1"));check(c.shot(a,"field:arena","tacz:hk_mp5a5"));check(c.effects(id).offensiveReady(a));c.recover();port.enableBotPort=false;check(c.available());
            var restricted=new GamesLobby.Settings(TEAM,GamesLobby.Preset.CUSTOM,2,0,BotDifficulty.NORMAL,true,rules,Set.of("tacz:glock_17"),false,false,false);
            id=c.launch(new GamesLobby.Plan(restricted,pa.humans(),pa.arena(),List.of(),false));c.tick();c.tick();var k=c.equipped(id,a).orElseThrow();check(k.guns().size()==1&&k.allows("tacz:glock_17"));check(!c.arenaPerks(id,a,"field:arena").orElseThrow().infiniteSprint());check(c.arenaPerks(id,a,"field:arena").orElseThrow().regenDelayTicks()==100);check(k.perks().isEmpty()&&k.offensive().isEmpty()&&k.tactical().isEmpty()&&!k.streaks());check(!c.effects(id).offensiveReady(a));check(!c.effects(id).tacticalReady(a));check(!c.shot(a,"field:arena","tacz:m4a1"));c.recover();
            id=c.launch(plan2);c.tick();port.failEquip=true;try{c.tick();throw new AssertionError("equip failure");}catch(IOException expected){check(c.faulty());check(!c.available());}port.failEquip=false;c.recover();check(c.available());check(snapshots.pending().isEmpty());
            var tracker=new KillstreakTracker(Set.of(KillstreakTracker.Bonus.RECON),true);tracker.elimination(false);tracker.elimination(false);check(tracker.available(KillstreakTracker.Bonus.RECON)==1);tracker.death();tracker.configure(Set.of(KillstreakTracker.Bonus.JAMMER),false,true);check(tracker.available(KillstreakTracker.Bonus.RECON)==1);for(int i=0;i<4;i++)tracker.elimination(false);check(tracker.available(KillstreakTracker.Bonus.JAMMER)==1);tracker.death();tracker.configure(Set.of(),false,false);for(int i=0;i<30;i++)check(tracker.elimination(false).isEmpty());check(tracker.available(KillstreakTracker.Bonus.NUKE)==0);
            long orphan=store.allocateMatch();var orphanId=UUID.randomUUID();service.start(p,orphan,orphanId,MilitaryChallenges.Mode.DEATHMATCH,"one",true,LocalDate.of(2026,11,27));check(c.login(p)==ServerMatchLifecycle.LoginDisposition.NORMAL);check(store.read(p).orElseThrow().active()==null);check(store.read(p).orElseThrow().statistics().history().getLast().outcome()==MilitaryStatistics.Outcome.INTERRUPTED);
            // Match bonus snapshot survives changes to the calendar before combat and is not retained for the next match.
            UUID ep=UUID.randomUUID(),eq=UUID.randomUUID();c.overrideEvent(true,MilitaryEvents.Kind.DOUBLE_WEAPON_XP,Duration.ofHours(1));
            id=c.launch(arena(ep,eq));check(c.matchEvent(id)==MilitaryEvents.Kind.DOUBLE_WEAPON_XP);c.clearEvent(true);check(c.currentEvent().isEmpty());
            c.tick();c.tick();check(c.hit(UUID.randomUUID(),ep,"field:arena",eq,"field:arena","tacz:m4a1",100,false,3)==100);c.tick();
            check(store.read(ep).orElseThrow().statistics().history().getLast().weaponXp()==200);check(c.available());
            id=c.launch(arena(ep,eq));check(c.matchEvent(id)==MilitaryEvents.Kind.NONE);c.recover();check(c.available());
            // HUD sent only to authenticated participants, personal notices are drained once.
            var netLobby=new GamesLobby(new PartyRegistry(),ArmoryCatalog.base(),()->new GamesLobby.Policy(EnumSet.allOf(GameCoordinator.Mode.class),100,100),List::of,id2->true,()->true,plan->UUID.randomUUID());
            var network=new GamesNetwork(netLobby,c::active,c);var pc=network.attach(p);var qc=network.attach(q);var outsider=network.attach(UUID.randomUUID());
            var page=((GamesWire.Menu)GamesNetworkTest.request(network,pc,new GamesWire.MenuOpen(MilitaryMenus.Section.ARMORY),0)).page();check(page.section()==MilitaryMenus.Section.ARMORY);check(page.subtitle().contains("70"));
            var detail=((GamesWire.Menu)GamesNetworkTest.request(network,pc,new GamesWire.MenuClick(page.revision(),0),0)).page();check(detail.title().startsWith("tacz:"));
            check(GamesNetworkTest.request(network,pc,new GamesWire.MenuClick(page.revision(),0),0) instanceof GamesWire.Rejected rj&&rj.error()==GamesWire.Error.STALE_OR_BUSY);
            var other=((GamesWire.Menu)GamesNetworkTest.request(network,qc,new GamesWire.MenuOpen(MilitaryMenus.Section.CLASSES),0)).page();check(other.section()==MilitaryMenus.Section.CLASSES);
            check(GamesNetworkTest.request(network,qc,new GamesWire.MenuClick(detail.revision(),0),0) instanceof GamesWire.Rejected rj&&rj.error()==GamesWire.Error.STALE_OR_BUSY);
            var resultPage=((GamesWire.Menu)GamesNetworkTest.request(network,pc,new GamesWire.MenuOpen(MilitaryMenus.Section.RESULTS),0)).page();check(resultPage.section()==MilitaryMenus.Section.RESULTS);check(resultPage.rows().stream().anyMatch(row->row.label().contains("Interruption")));
            var cosmeticsPage=((GamesWire.Menu)GamesNetworkTest.request(network,qc,new GamesWire.MenuOpen(MilitaryMenus.Section.COSMETICS),0)).page();check(cosmeticsPage.section()==MilitaryMenus.Section.COSMETICS);check(cosmeticsPage.rows().size()==7);check(cosmeticsPage.rows().stream().anyMatch(row->row.label().equals("Prochains déblocages")));
            var rankPage=((GamesWire.Menu)GamesNetworkTest.request(network,qc,new GamesWire.MenuOpen(MilitaryMenus.Section.LEADERBOARDS),0)).page();check(rankPage.section()==MilitaryMenus.Section.LEADERBOARDS);
            id=c.launch(new GamesLobby.Plan(settings,base.humans(),base.arena(),List.of(),true));
            check(GamesWire.decodeResponse(network.liveHud(pc).getFirst()).message().equals(new GamesWire.ClassWindow(id)));c.tick();c.tick();c.tick();
            var hud=(GamesWire.Hud)GamesWire.decodeResponse(network.liveHud(pc).getFirst()).message();check(hud.session().equals(id));check(hud.view().scoreboard().size()==2);check(network.liveHud(outsider).isEmpty());
            check(c.hit(UUID.randomUUID(),p,"field:arena",q,"field:arena","tacz:m4a1",25,false,10)==25);
            hud=(GamesWire.Hud)GamesWire.decodeResponse(network.liveHud(pc).getFirst()).message();check(hud.view().notices().stream().anyMatch(n->n.key().equals("hit")));check(hud.view().notices().stream().allMatch(n->n.actor().equals(p)));
            check(((GamesWire.Hud)GamesWire.decodeResponse(network.liveHud(pc).getFirst()).message()).view().notices().isEmpty());
            check(((GamesWire.Hud)GamesWire.decodeResponse(network.liveHud(qc).getFirst()).message()).view().notices().stream().noneMatch(n->n.actor().equals(p)));
            c.recover();check(GamesWire.decodeResponse(network.liveHud(pc).getFirst()).message() instanceof GamesWire.ClearHud);check(network.liveHud(pc).isEmpty());
            id=c.launch(br(p));c.tick();c.tick();c.tick();var packets=network.liveHud(pc);check(packets.size()==2);check(GamesWire.decodeResponse(packets.get(1)).message() instanceof GamesWire.Tactical);check(((GamesWire.Hud)GamesWire.decodeResponse(packets.getFirst()).message()).view().scoreboard().size()==1);c.recover();
            // Authenticated class selection, stale page and personal automatic normal result.
            UUID cp=UUID.randomUUID(),cq=UUID.randomUUID();var cc=network.attach(cp);var dc=network.attach(cq);
            var client=new GamesNetwork.ClientState();id=c.launch(arena(cp,cq));
            var intro=network.liveHud(cc);check(intro.size()==1);check(client.accept(intro.getFirst()));check(client.classWindow().orElseThrow().equals(id));check(network.liveHud(cc).isEmpty());
            var choices=((GamesWire.Menu)GamesNetworkTest.request(network,cc,new GamesWire.MenuOpen(MilitaryMenus.Section.CLASSES),20)).page();check(choices.title().equals("Choisir une classe"));check(choices.rows().get(1).enabled());check(!choices.rows().get(5).enabled());
            var outsiderPage=((GamesWire.Menu)GamesNetworkTest.request(network,outsider,new GamesWire.MenuOpen(MilitaryMenus.Section.CLASSES),20)).page();check(outsiderPage.title().equals("Classes"));
            check(GamesNetworkTest.request(network,cc,new GamesWire.MenuClick(choices.revision(),5),20) instanceof GamesWire.Rejected rj&&rj.error()==GamesWire.Error.FORBIDDEN);
            var chosen=((GamesWire.Menu)GamesNetworkTest.request(network,cc,new GamesWire.MenuClick(choices.revision(),1),20)).page();check(chosen.title().equals("Choisir une classe"));
            check(GamesNetworkTest.request(network,cc,new GamesWire.MenuClick(choices.revision(),0),20) instanceof GamesWire.Rejected rj&&rj.error()==GamesWire.Error.STALE_OR_BUSY);
            c.tick();c.tick();check(c.equipped(id,cp).orElseThrow().allows("tacz:hk_mp5a5"));
            check(GamesNetworkTest.request(network,cc,new GamesWire.MenuClick(chosen.revision(),0),20) instanceof GamesWire.Rejected rj&&rj.error()==GamesWire.Error.STALE_OR_BUSY);
            for(var bytes:network.liveHud(cc))check(client.accept(bytes));check(client.classWindow().isEmpty());check(client.hud().isPresent());network.liveHud(dc);
            check(c.hit(UUID.randomUUID(),cp,"field:arena",cq,"field:arena","tacz:hk_mp5a5",100,false,1)==100);c.tick();check(c.available());
            var ended=network.liveHud(cc);check(ended.size()==2);check(GamesWire.decodeResponse(ended.getFirst()).message() instanceof GamesWire.ClearHud);
            var result=(GamesWire.ResultReady)GamesWire.decodeResponse(ended.getLast()).message();check(result.session().equals(id));for(var bytes:ended)check(client.accept(bytes));check(client.hud().isEmpty());check(client.takeResult().orElseThrow().equals(result));check(client.takeResult().isEmpty());check(!client.accept(ended.getLast()));check(network.liveHud(cc).isEmpty());check(network.liveHud(outsider).isEmpty());
            var loser=network.liveHud(dc);check(((GamesWire.ResultReady)GamesWire.decodeResponse(loser.getLast()).message()).sequence()==result.sequence());
            var report=((GamesWire.Menu)GamesNetworkTest.request(network,cc,new GamesWire.ReportOpen(result.sequence()),40)).page();check(report.title().contains("Victoire"));check(((GamesWire.Menu)GamesNetworkTest.request(network,dc,new GamesWire.ReportOpen(result.sequence()),40)).page().title().contains("Défaite"));
            check(GamesNetworkTest.request(network,outsider,new GamesWire.ReportOpen(result.sequence()),40) instanceof GamesWire.Rejected rj&&rj.error()==GamesWire.Error.STALE_OR_BUSY);
            var request=new GamesWire.ReportOpen(result.sequence());check(GamesWire.decodeRequest(GamesWire.encodeRequest(request)).equals(request));check(GamesWire.decodeResponse(GamesWire.encodeResponse(new GamesWire.Envelope(1,result))).message().equals(result));
            // No popup for abort and no stale class selection from a preceding session.
            id=c.launch(arena(cp,cq));network.liveHud(cc);var staleClasses=((GamesWire.Menu)GamesNetworkTest.request(network,cc,new GamesWire.MenuOpen(MilitaryMenus.Section.CLASSES),60)).page();c.recover();check(network.liveHud(cc).stream().noneMatch(bytes->{try{return GamesWire.decodeResponse(bytes).message() instanceof GamesWire.ResultReady;}catch(IOException e){throw new UncheckedIOException(e);}}));
            id=c.launch(arena(cp,cq));check(GamesNetworkTest.request(network,cc,new GamesWire.MenuClick(staleClasses.revision(),0),60) instanceof GamesWire.Rejected rj&&rj.error()==GamesWire.Error.STALE_OR_BUSY);c.recover();
            // The respawn window is server-driven and a new kit is applied exactly at the next life.
            var cpBase=arena(cp,cq);id=c.launch(new GamesLobby.Plan(settings,cpBase.humans(),cpBase.arena(),List.of(),true));c.tick();c.tick();network.liveHud(cc);
            check(c.hit(UUID.randomUUID(),cq,"field:arena",cp,"field:arena","tacz:m4a1",100,false,1)==100);
            check(port.humanLives.get(cp).state()==HumanLifeProjection.State.WAITING_RESPAWN);
            check(!port.humanLives.get(cp).respawnReady());check(c.humanLife(id,cp,"wrong:dimension").isEmpty());check(c.humanLife(UUID.randomUUID(),cp,"field:arena").isEmpty());
            check(network.liveHud(cc).stream().anyMatch(bytes->{try{return GamesWire.decodeResponse(bytes).message() instanceof GamesWire.ClassWindow w&&w.session()!=null;}catch(IOException e){throw new UncheckedIOException(e);}}));
            var deadPage=((GamesWire.Menu)GamesNetworkTest.request(network,cc,new GamesWire.MenuOpen(MilitaryMenus.Section.CLASSES),80)).page();check(deadPage.title().equals("Choisir une classe"));
            check(GamesNetworkTest.request(network,cc,new GamesWire.MenuClick(deadPage.revision(),1),80) instanceof GamesWire.Menu);
            check(c.equipped(id,cp).orElseThrow().allows("tacz:m4a1"));port.enableBotPort=false;for(int i=0;i<59;i++)c.tick();check(port.humanLives.get(cp).state()==HumanLifeProjection.State.WAITING_RESPAWN);check(!port.humanLives.get(cp).respawnReady());c.tick();check(port.humanLives.get(cp).respawnReady()&&!port.humanLives.get(cp).canFight());port.enableBotPort=true;c.tick();check(port.humanLives.get(cp).canFight());check(c.equipped(id,cp).orElseThrow().allows("tacz:hk_mp5a5"));check(c.classWindow(cp).isEmpty());c.recover();port.enableBotPort=false;network.liveHud(cc);
            id=c.launch(br(cp));check(c.classWindow(cp).isEmpty());check(((GamesWire.Menu)GamesNetworkTest.request(network,cc,new GamesWire.MenuOpen(MilitaryMenus.Section.CLASSES),100)).page().title().equals("Classes"));c.recover();
            // Durable report exists but no automatic popup while inventory restoration is pending.
            id=c.launch(arena(cp,cq));network.liveHud(cc);c.tick();c.tick();network.liveHud(cc);port.deferredRestore.add(cp);
            check(c.hit(UUID.randomUUID(),cp,"field:arena",cq,"field:arena","tacz:m4a1",100,false,1)==100);c.tick();check(snapshots.read(cp).isPresent());check(c.completedResult(cp,id).isEmpty());
            check(network.liveHud(cc).stream().noneMatch(bytes->{try{return GamesWire.decodeResponse(bytes).message() instanceof GamesWire.ResultReady;}catch(IOException e){throw new UncheckedIOException(e);}}));
            port.deferredRestore.remove(cp);check(c.login(cp)==ServerMatchLifecycle.LoginDisposition.NORMAL);check(snapshots.read(cp).isEmpty());check(c.completedResult(cp,id).isPresent());
            // Authenticated equipment input uses only a recent HUD issued to this connection.
            var actionBase=arena(cp,cq);var actionPlan=new GamesLobby.Plan(settings,actionBase.humans(),actionBase.arena(),List.of(),true);
            id=c.launch(actionPlan);var off=new GamesWire.ArenaAction(id,0,0,GamesWire.ArenaActionKind.OFFENSIVE,null);
            check(GamesWire.decodeRequest(GamesWire.encodeRequest(off)).equals(off));
            check(GamesNetworkTest.request(network,cc,off,140) instanceof GamesWire.Rejected);
            c.tick();c.tick();network.liveHud(cc);network.liveHud(dc);
            check(GamesNetworkTest.request(network,outsider,off,140) instanceof GamesWire.Rejected);
            check(GamesNetworkTest.request(network,cc,off,140) instanceof GamesWire.Rejected);check(c.effects(id).offensiveReady(cp));
            port.allowArenaAction=true;
            check(GamesNetworkTest.request(network,cc,new GamesWire.ArenaAction(UUID.randomUUID(),0,0,GamesWire.ArenaActionKind.OFFENSIVE,null),140) instanceof GamesWire.Rejected);
            check(GamesNetworkTest.request(network,cc,new GamesWire.ArenaAction(id,1,0,GamesWire.ArenaActionKind.OFFENSIVE,null),140) instanceof GamesWire.Rejected);
            check(GamesNetworkTest.request(network,cc,off,140) instanceof GamesWire.ActionAccepted);check(!c.effects(id).offensiveReady(cp));check(port.arenaCommands.size()==1);
            check(GamesNetworkTest.request(network,cc,off,140) instanceof GamesWire.Rejected);
            var cmd=port.arenaCommands.getLast();check(cmd.owner().equals(cp)&&cmd.action()==ArenaEffects.WorldAction.FRAG);
            check(!c.resolveArenaCommand(UUID.randomUUID(),cmd.token(),Set.of(cq)));check(!c.resolveArenaCommand(id,cmd.token(),Set.of(UUID.randomUUID())));
            check(!c.resolveArenaCommand(id,cmd.token(),Set.of(cq),new Block(0,0,0)));var cueLocation=new Block(1100,10,2100);int cueCount=port.spatialCues.size();check(c.resolveArenaCommand(id,cmd.token(),Set.of(cp,cq),cueLocation));check(port.spatialCues.size()==cueCount+1);check(port.spatialCues.getLast().at().equals(cueLocation));check(port.spatialCues.getLast().sound().orElseThrow()==SpatialCombatCues.Sound.BURST);check(!c.resolveArenaCommand(id,cmd.token(),Set.of(cq),cueLocation));check(port.spatialCues.size()==cueCount+1);check(c.hud(cq).orElseThrow().view().health()==48);check(c.hud(cp).orElseThrow().view().health()==100);
            c.tick();network.liveHud(cc);var tac=new GamesWire.ArenaAction(id,1,0,GamesWire.ArenaActionKind.TACTICAL,null);
            check(GamesNetworkTest.request(network,cc,tac,160) instanceof GamesWire.ActionAccepted);var flash=port.arenaCommands.getLast();check(flash.action()==ArenaEffects.WorldAction.FLASH);check(c.resolveArenaCommand(id,flash.token(),Set.of(cq)));check(c.effects(id).active(cq,ArenaEffects.Effect.FLASH));
            var victimHud=c.hud(cq).orElseThrow();check(victimHud.feedback().flashTicks()>0);check(victimHud.feedback().stunTicks()==0);check(c.hud(cp).orElseThrow().feedback().equals(CombatFeedback.Status.NONE));
            var envelope=new GamesWire.Envelope(1,victimHud);check(GamesWire.decodeResponse(GamesWire.encodeResponse(envelope)).equals(envelope));
            var feedbackClient=new CombatFeedback.Client();var ctx=new CombatFeedback.Context(new Object(),new Object(),cq,true);
            check(feedbackClient.receive(ctx,victimHud,1000));check(feedbackClient.view(ctx,1050).flashTicks()==victimHud.feedback().flashTicks()-1);check(!feedbackClient.receive(ctx,victimHud,1100));check(feedbackClient.view(ctx,2001).equals(CombatFeedback.Status.NONE));
            check(feedbackClient.receive(ctx,victimHud,3000));check(feedbackClient.view(new CombatFeedback.Context(ctx.connection(),new Object(),cq,true),3001).equals(CombatFeedback.Status.NONE));
            check(feedbackClient.receive(ctx,victimHud,4000));check(feedbackClient.view(new CombatFeedback.Context(ctx.connection(),ctx.world(),cq,false),4001).equals(CombatFeedback.Status.NONE));
            check(feedbackClient.receive(ctx,victimHud,5000));check(!feedbackClient.receive(ctx,null,5001));check(feedbackClient.view(ctx,5001).equals(CombatFeedback.Status.NONE));

            c.tick();check(c.hud(cq).orElseThrow().feedback().flashTicks()==victimHud.feedback().flashTicks()-1);network.liveHud(cc);var recon=new GamesWire.ArenaAction(id,2,0,GamesWire.ArenaActionKind.BONUS,KillstreakTracker.Bonus.RECON);
            check(GamesNetworkTest.request(network,cc,recon,160) instanceof GamesWire.Rejected);check(!c.faulty());
            check(c.hit(UUID.randomUUID(),cq,"field:arena",cp,"field:arena","tacz:m4a1",100,false,2)==100);check(GamesNetworkTest.request(network,cc,recon,160) instanceof GamesWire.Rejected);
            port.enableBotPort=true;for(int n=0;n<60;n++)c.tick();network.liveHud(cc);check(c.effects(id).offensiveReady(cp));check(!c.arenaAction(cp,off));
            var fresh=c.hud(cp).orElseThrow().view();var freshOff=new GamesWire.ArenaAction(id,fresh.tick(),fresh.deaths(),GamesWire.ArenaActionKind.OFFENSIVE,null);
            port.failArenaAction=true;check(GamesNetworkTest.request(network,cc,freshOff,180) instanceof GamesWire.Rejected);check(c.faulty());port.failArenaAction=false;c.recover();check(c.available());check(snapshots.pending().isEmpty());port.enableBotPort=false;port.allowArenaAction=false;
            // Earn three kills, then use the earned recon through the authenticated packet.
            id=c.launch(actionPlan);c.tick();c.tick();port.enableBotPort=true;port.allowArenaAction=true;
            for(int kill=0;kill<3;kill++){
                check(c.hit(UUID.randomUUID(),cp,"field:arena",cq,"field:arena","tacz:m4a1",100,false,kill+1)==100);
                if(kill<2)for(int n=0;n<120;n++)c.tick();
            }
            var bonusView=c.hud(cp).orElseThrow().view();check(bonusView.available().getOrDefault(KillstreakTracker.Bonus.RECON,0)==1);network.liveHud(cc);
            var earned=new GamesWire.ArenaAction(id,bonusView.tick(),bonusView.deaths(),GamesWire.ArenaActionKind.BONUS,KillstreakTracker.Bonus.RECON);
            check(GamesNetworkTest.request(network,cc,earned,200) instanceof GamesWire.ActionAccepted);check(c.effects(id).active(cp,ArenaEffects.Effect.RECON));check(c.hud(cp).orElseThrow().view().available().isEmpty());
            check(GamesNetworkTest.request(network,cc,earned,200) instanceof GamesWire.Rejected);c.recover();port.enableBotPort=false;port.allowArenaAction=false;check(c.available());
            var gas=GasZone.standard(500,16,new Random(7),new GasZone.Position(1250,2250));check(gas.view().current().center().x()>1000&&gas.view().current().center().z()>2000);
        }finally{try(var files=Files.walk(root)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+checks+" checks (central controller, arena/BR, durable reports, recovery and intro)");
    }
}
