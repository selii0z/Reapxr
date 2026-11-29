package fr.reapxr.games.core;

import java.io.IOException;
import java.time.*;
import java.util.*;
import static fr.reapxr.games.core.MilitaryCombatEvents.*;

/** Single server-thread orchestrator. Native ports must validate physical state, never expose
 * this controller directly to packets. No Minecraft API is assumed in this implementation. */
public final class MilitaryMatchController implements GamesLobby.Launcher {
    public interface Port extends ServerMatchLifecycle.WorldPort, GunEventRouter.Port, BotMatchRuntime.Port, RoyaleInteractions.Port, OfflineAvatars.Port {
        /** Called after mounting the disposable map, before entering players. */
        void configure(UUID session, GamesLobby.Plan plan, ArenaDefinition map) throws IOException;
        /** Prevalidated ground spawns, in the same absolute coordinates as the map. */
        Map<UUID,GasZone.Position> royaleSpawns(UUID session, GamesLobby.Plan plan, ArenaDefinition map) throws IOException;
        /** Authoritative physical frame. Occupancy is ordered A..E. */
        Frame frame(UUID session) throws IOException;
        /** Replace temporary inventory, never append; native adapter must equip exact items and validate compatibility. */
        void equipLife(UUID session,UUID fighter,MatchLoadouts.Kit kit)throws IOException;
        /** Validate presence in the active physical arena and capability before any charge is spent. */
        default boolean arenaActionAllowed(UUID session,UUID actor,GamesWire.ArenaActionKind kind,ArenaEffects.WorldAction worldAction,KillstreakTracker.Bonus bonus)throws IOException{return false;}
        /** Schedule a server-owned world command; never resolve with client-supplied victims. */
        default void launchArenaCommand(UUID session,ArenaEffects.Command command)throws IOException{throw new IOException("Physical equipment unavailable");}
        /** Optional trusted flight adapter. Empty preserves the existing native command path. */
        default Optional<ArenaProjectiles.Launch> projectileLaunch(UUID session,ArenaEffects.Command command)throws IOException{return Optional.empty();}
        default ArenaProjectiles.Contact projectileTrace(UUID session,BotBrain.Pos from,BotBrain.Pos to)throws IOException{return ArenaProjectiles.Contact.UNAVAILABLE;}
        /** Trusted native target selection; the controller still validates roster and token. */
        default Set<UUID> projectileTargets(UUID session,ArenaProjectiles.Impact impact)throws IOException{return Set.of();}
        default void projectileVisuals(UUID session,List<ArenaProjectiles.Flight> flights)throws IOException{}
        /** Presentation only; adapter verifies session, dimension and current recipients. */
        default void arenaCues(UUID session,List<SpatialCombatCues.Cue> cues)throws IOException {}
        default boolean verifyRoyaleRevive(UUID session,UUID helper,UUID target)throws IOException{return false;}
        default boolean verifyRoyalePing(UUID session,UUID actor,RoyaleTactics.Kind kind,ArenaDefinition.Block location)throws IOException{return false;}
        default HudMatchViews.Ammo hudAmmo(UUID fighter){return null;}
        /** Trusted, synchronous adapter: only reserve ammo, never drop items. Default disabled. */
        default void scavengeAmmo(ArenaPerkProjection perk,String gun)throws IOException {}
        /** Atomically create an unarmed, non-lootable bot in a safe arena spawn. False means no side effects.
         * Never reuse the human entity, equipment or persistent identity. Default disabled. */
        default boolean spawnReplacement(UUID session,UUID absent,UUID bot,ArenaMatch.Side side)throws IOException{return false;}
        /** Idempotent removal, including partial creation; no item drops or residual native routing. */
        default void discardReplacement(UUID session,UUID absent,UUID bot)throws IOException{throw new IOException("Replacement cleanup unavailable");}
        /** Confirm the physical body is still registered in the mounted world. Never trust a client or tag alone. */
        default Optional<UUID> physicalRoyaleBodyOwner(UUID session,UUID entity)throws IOException{return Optional.empty();}
        /** Project only authenticated, online humans; no vanilla death or kit grant. */
        default void projectHumanLife(HumanLifeProjection life)throws IOException {}
        /** Server-controlled introduction barrier. No match combat until all arrivals are ready. */
        default boolean introductionReady(UUID session)throws IOException{return true;}
        default void onStart(UUID session) throws IOException {}
        default void onTick(UUID session, List<ArenaMatch.Score> arena, List<RoyaleMatch.View> royale) throws IOException {}
    }
    public record Frame(List<Set<UUID>> occupancy, Map<UUID,GasZone.Position> positions) {
        public Frame { occupancy=occupancy.stream().map(Set::copyOf).toList(); positions=Map.copyOf(positions); }
    }
    private final Thread owner=Thread.currentThread();
    private final Port port; private final ArenaSessionManager maps; private final MilitaryProfileStore store;
    private final SurvivalSnapshotStore snapshots; private final MilitaryProgressService progress; private final ArmoryCatalog catalog; private final Clock clock;
    private final Random random; private final String dimension; private final int introTicks;
    private final ServerMatchLifecycle lifecycle; private final MilitaryEvents calendar;
    private MilitaryAdministration.Settings administration=MilitaryAdministration.Settings.defaults(); private boolean administrationAttached;
    private Set<String> featured=Set.of(); private Run run; private boolean faulty;
    private static final class Run {
        final MatchPresence presence; OfflineAvatars offlineAvatars;
        final GamesLobby.Plan plan; final MilitaryEvents.Kind event; final int xpPercent; UUID id; String map; long number; int intro;
        final Set<UUID> left=new HashSet<>(), released=new HashSet<>(); final Set<UUID> opened=new HashSet<>();
        ArenaMatch arena; RoyaleMatch royale; ArenaCombatBridge ab; RoyaleCombatBridge rb; RoyaleInteractions interactions; RoyaleTactics tactics; MilitaryCombatEvents events; ArenaEffects effects; SpatialCombatCues spatialCues; ArenaProjectiles projectiles; GunEventRouter guns; BotMatchRuntime bots;
        final Map<UUID,UUID> replacements=new HashMap<>();
        final Set<UUID> replacementAttempts=new HashSet<>();
        final Map<UUID,MatchLoadouts.Selection> choices=new HashMap<>();
        final Map<UUID,MatchLoadouts.Kit> equipped=new HashMap<>();
        final Map<UUID,Long> lastActionHudTick=new HashMap<>();
        final Map<UUID,ArenaIntel.Scan> scans=new HashMap<>();
        boolean started, normalFinish;
        Map<UUID,GasZone.Position> hudPositions=Map.of();
        final Map<UUID,ArrayDeque<Notice>> hudNotices=new HashMap<>();
        Run(GamesLobby.Plan p,int i,MilitaryEvents.Kind event,int xpPercent){plan=p;presence=new MatchPresence(p.humans());intro=i;this.event=event;this.xpPercent=xpPercent;}
        long elapsed(){return arena!=null?arena.elapsed():royale!=null?royale.elapsed():0;}
        boolean finished(){return arena!=null?arena.status()==ArenaMatch.Status.FINISHED:royale!=null&&royale.status()==RoyaleMatch.Status.FINISHED;}
        MilitaryChallenges.Mode mode(){return switch(plan.settings().mode()){case BATTLE_ROYALE->MilitaryChallenges.Mode.ROYALE;case DOMINATION->MilitaryChallenges.Mode.DOMINATION;case MATCH_A_MORT->MilitaryChallenges.Mode.DEATHMATCH;default->throw new IllegalStateException();};}
    }
    public MilitaryMatchController(Port port,ArenaSessionManager maps,SurvivalSnapshotStore snapshots,MilitaryProfileStore store,MilitaryProgressService progress,ArmoryCatalog catalog,String dimension,Clock clock,Random random,int introTicks){
        this.snapshots=Objects.requireNonNull(snapshots);this.port=Objects.requireNonNull(port);this.maps=Objects.requireNonNull(maps);this.store=Objects.requireNonNull(store);this.progress=Objects.requireNonNull(progress);this.catalog=Objects.requireNonNull(catalog);this.dimension=Objects.requireNonNull(dimension);this.clock=Objects.requireNonNull(clock);this.calendar=new MilitaryEvents(clock);this.random=Objects.requireNonNull(random);if(introTicks<1||introTicks>1200)throw new IllegalArgumentException("Intro");this.introTicks=introTicks;
        lifecycle=new ServerMatchLifecycle(snapshots,new ServerMatchLifecycle.WorldPort(){
            public boolean legacyGameActive(){return port.legacyGameActive();}
            public byte[] capture(UUID p)throws IOException{return port.capture(p);}
            public void prepare(GameCoordinator.Session session)throws IOException{prepareRun(session);}
            public void enter(UUID p,UUID id)throws IOException{port.enter(p,id);}
            public boolean restoreAndPersist(UUID p,byte[] b)throws IOException{if(run!=null&&run.offlineAvatars!=null){removeReplacement(run,p);run.offlineAvatars.discard(p,port);}return port.restoreAndPersist(p,b);}
            public boolean resume(UUID p,UUID id)throws IOException{
                Run r=require(id);
                if(r.offlineAvatars!=null&&r.offlineAvatars.body(p))return r.offlineAvatars.resume(p,r.royale.view(p),port);
                return port.resume(p,id);
            }
            public void depart(UUID p,UUID id)throws IOException{departRun(p,id);}
            public void quiesce(UUID id)throws IOException{quiesceRun(id);}
            public void cleanup(UUID id)throws IOException{cleanupRun(id);}
            public void cleanupOrphans()throws IOException{port.cleanupOrphans();maps.cleanupOrphans();}
        });
    }
    private void thread(){if(Thread.currentThread()!=owner)throw new IllegalStateException("Not server thread");}
    private LocalDate date(){return LocalDate.now(clock);}
    MilitaryMenus menus(){thread();return new MilitaryMenus(progress,catalog,clock,p->!faulty&&!legacyActive()&&active().map(s->!s.players().contains(p)).orElse(true),this::classWindow,this::selectClass); }
    public Optional<GameCoordinator.Session> active(){thread();return lifecycle.active();}
    public boolean available(){thread();return !faulty&&run==null&&maps.idle()&&lifecycle.canStartLegacy();}
    public boolean canStartLegacy(Set<UUID> humans)throws IOException{thread();return administration.policy().enabled().contains(GameCoordinator.Mode.ZOMBIES)&&available()&&lifecycle.canStartLegacy(humans);}
    /** Shared global admission; Zombies owns its separate physical session and restoration path. */
    public boolean reserveZombie(UUID session,Set<UUID> humans)throws IOException{
        thread();return canStartLegacy(humans)&&lifecycle.reserveZombie(session,humans);
    }
    public boolean zombieEquipmentLease(UUID session,UUID player,String physicalDimension)throws IOException{
        thread();return dimension.equals(physicalDimension)&&lifecycle.zombieEquipmentLease(session,player);
    }
    public void releaseZombie(UUID session)throws IOException{thread();lifecycle.releaseZombie(session);}
    public void recoverBoot()throws IOException{thread();if(run!=null)throw new IllegalStateException("Live run");lifecycle.recoverBoot();faulty=false;}
    public void featured(Set<String> ids){thread();featured=Set.copyOf(ids);}
    public Optional<MilitaryEvents.Window> currentEvent(){thread();return calendar.current();}
    public void overrideEvent(boolean administrator,MilitaryEvents.Kind kind,Duration duration){thread();if(administrationAttached)throw new IllegalStateException("Use persistent administration");calendar.override(administrator,kind,duration);}
    public void clearEvent(boolean administrator){thread();if(administrationAttached)throw new IllegalStateException("Use persistent administration");calendar.clear(administrator);}
    void attachAdministration(MilitaryAdministration.Settings settings){thread();if(administrationAttached||run!=null||legacyActive())throw new IllegalStateException("Administration attachment requires idle controller");administrationAttached=true;updateAdministration(settings);}
    void updateAdministration(MilitaryAdministration.Settings settings){thread();administration=Objects.requireNonNull(settings);calendar.restoreManual(settings.manualEvent());}
    boolean legacyActive(){thread();return port.legacyGameActive()||lifecycle.zombieReserved();}
    public MilitaryEvents.Kind matchEvent(UUID session){return require(session).event;}
    public List<MapRotation.Arena> catalog(){thread();return maps.catalog();}
    /** Construct once during native bootstrap; shares the same global idle gate as game launch.
     * Physical validation must inspect the staged template, not the live survival world. */
    public ArenaEditorMenus arenaEditorMenus(ArenaManifestStore manifests,java.util.function.Predicate<UUID> administrators,ArenaEditor.PhysicalValidator validator){
        thread();return new ArenaEditorMenus(new ArenaEditor(manifests,administrators,this::available,validator),maps::replaceDefinitions);
    }
    private Run require(UUID id){thread();if(run==null||!Objects.equals(run.id,id))throw new IllegalStateException("Stale session");return run;}
    private boolean running(){return !faulty&&run!=null&&lifecycle.active().filter(s->s.phase()==GameCoordinator.Phase.RUNNING).isPresent()&&!run.finished();}
    @Override public UUID launch(GamesLobby.Plan plan)throws IOException{
        thread();Objects.requireNonNull(plan);if(!available())throw new IllegalStateException("Server unavailable");validate(plan);if(plan.mapId()!=null&&catalog().stream().noneMatch(a->a.id().equals(plan.mapId())&&a.available()&&a.variants().contains(plan.settings().variant())&&plan.settings().fighters()>=a.min()&&plan.settings().fighters()<=a.max()))throw new IllegalStateException("Selected map unavailable");var policy=administration.policy();if(!policy.enabled().contains(plan.settings().mode())||plan.settings().fighters()>policy.maxFighters()||plan.settings().fighters()-plan.humans().size()>policy.maxBots())throw new IllegalStateException("Server policy rejects launch");run=new Run(plan,introTicks,calendar.forMatch(plan.settings().variant()),administration.xpPercent());
        try{return lifecycle.prepare(plan.settings().mode(),plan.humans()).id();}
        catch(IOException|RuntimeException e){if(lifecycle.active().isEmpty())run=null;else faulty=true;throw e;}
    }
    private static void validate(GamesLobby.Plan p){
        var ids=new HashSet<UUID>();var humans=new HashSet<UUID>();boolean br=p.settings().variant()==MapRotation.Variant.BR;
        if(br){if(!p.arena().isEmpty())throw new IllegalArgumentException("Mixed roster");for(var f:p.royale()){if(!ids.add(f.id()))throw new IllegalArgumentException("Duplicate fighter");if(!f.bot())humans.add(f.id());}}
        else{if(p.settings().variant()==MapRotation.Variant.ZOMBIES||!p.royale().isEmpty())throw new IllegalArgumentException("Unsupported roster");for(var f:p.arena()){if(!ids.add(f.id()))throw new IllegalArgumentException("Duplicate fighter");if(!f.bot())humans.add(f.id());}}
        if(ids.size()!=p.settings().fighters()||humans.isEmpty()||!humans.equals(p.humans()))throw new IllegalArgumentException("Roster mismatch");
    }
    private void prepareRun(GameCoordinator.Session s)throws IOException{
        Run r=run;r.id=s.id();var promoted=new HashSet<>(featured);promoted.addAll(r.event.featured());var a=maps.prepare(s,r.plan.settings().variant(),r.plan.settings().fighters(),promoted,random,r.plan.mapId());r.map=a.map().id();port.configure(r.id,r.plan,a.map());port.prepare(s);
        if(r.plan.settings().variant()==MapRotation.Variant.BR){
            var spawns=Map.copyOf(port.royaleSpawns(r.id,r.plan,a.map()));var b=a.map().bounds();
            if(spawns.size()!=r.plan.royale().size()||new HashSet<>(spawns.values()).size()!=spawns.size()||spawns.values().stream().anyMatch(p->p.x()<b.min().x()||p.x()>b.max().x()||p.z()<b.min().z()||p.z()>b.max().z()))throw new IOException("Invalid BR spawns");
            int size=Math.min(b.max().x()-b.min().x(),b.max().z()-b.min().z());var center=new GasZone.Position((b.min().x()+b.max().x())/2.0,(b.min().z()+b.max().z())/2.0);
            r.royale=new RoyaleMatch(r.plan.settings().squadSize(),r.plan.royale(),spawns,GasZone.standard(size,r.plan.settings().fighters(),random,center));
        }else r.arena=new ArenaMatch(r.plan.settings().rules(),r.plan.arena());
    }
    private void closeOrphan(UUID p)throws IOException{
        var old=store.read(p);if(old.isEmpty()||old.get().active()==null)return;var m=old.get();var a=m.active();
        progress.finish(new MilitaryStatistics.Report(m.challenges().match(),a.id(),p,a.mode(),a.map(),clock.instant(),0,MilitaryStatistics.Outcome.INTERRUPTED,a.eligible(),OptionalInt.empty(),MilitaryStatistics.Counts.empty(),0,Map.of(),0,0));
    }
    /** Only a live, human arena participant during introduction or while awaiting respawn. */
    Optional<UUID> classWindow(UUID player){
        thread();if(faulty||run==null||run.arena==null||run.left.contains(player)||run.presence.offline(player)||!run.plan.humans().contains(player))return Optional.empty();
        var phase=lifecycle.active().orElseThrow().phase();
        return phase==GameCoordinator.Phase.INTRO||(phase==GameCoordinator.Phase.RUNNING&&!run.finished()&&run.arena.scores().stream().anyMatch(s->s.fighter().id().equals(player)&&s.present()&&s.health()==0))?Optional.of(run.id):Optional.empty();
    }
    /** Read only durable, restored normal match results, never a pending inventory recovery. */
    Optional<GamesWire.ResultReady> completedResult(UUID player,UUID match)throws IOException{
        thread();if(faulty||active().isPresent()||snapshots.read(player).isPresent())return Optional.empty();
        return store.read(player).flatMap(p->p.statistics().history().stream().filter(r->r.matchId().equals(match)&&Set.of(MilitaryStatistics.Outcome.WIN,MilitaryStatistics.Outcome.LOSS,MilitaryStatistics.Outcome.DRAW).contains(r.outcome())).findFirst()).map(r->new GamesWire.ResultReady(r.matchId(),r.sequence()));
    }
    /** Trusted server entry point; sender identity must come from the connection, not the payload. */
    public void selectClass(UUID session,UUID player,MatchLoadouts.Selection choice)throws IOException{
        Run r=require(session);if(classWindow(player).filter(session::equals).isEmpty())throw new IllegalStateException("Change before combat or respawn");
        kit(r,player,Objects.requireNonNull(choice));r.choices.put(player,choice);
    }
    private MatchLoadouts.Kit kit(Run r,UUID fighter,MatchLoadouts.Selection choice)throws IOException{
        var profile=r.plan.humans().contains(fighter)?store.read(fighter):Optional.<MilitaryProfile>empty();
        var arm=profile.isPresent()?MilitaryArmory.restore(catalog,profile.get().armory()):new MilitaryArmory(catalog);
        var rank=profile.map(p->p.challenges().rank()).orElse(MilitaryRank.initial());
        return MatchLoadouts.project(MatchLoadouts.resolve(arm,rank,choice),r.plan.settings(),catalog,rank);
    }
    private void equip(Run r,UUID fighter)throws IOException{
        if(r.left.contains(fighter))return;
        MatchLoadouts.Kit kit;
        if(r.royale!=null)kit=MatchLoadouts.starter(catalog);
        else {var choice=r.choices.getOrDefault(fighter,new MatchLoadouts.Selection(false,0));
            try{kit=kit(r,fighter,choice);}catch(IllegalArgumentException|IllegalStateException ex){kit=kit(r,fighter,new MatchLoadouts.Selection(false,0));r.choices.remove(fighter);}
        }
        port.equipLife(r.id,fighter,kit);r.equipped.put(fighter,kit);
        if(r.arena!=null){r.events.configureLife(fighter,kit);r.effects.equip(fighter,kit);}
    }
    ArenaEffects effects(UUID session){return Objects.requireNonNull(require(session).effects);}
    public Optional<MatchLoadouts.Kit> equipped(UUID session,UUID fighter){return Optional.ofNullable(require(session).equipped.get(fighter));}
    private void startRun(Run r)throws IOException{
        r.number=store.allocateMatch();var fighters=new ArrayList<Fighter>();
        for(UUID p:r.plan.humans().stream().sorted().toList()){closeOrphan(p);progress.loadOrCreate(p,date(),random.nextLong());r.opened.add(p);progress.start(p,r.number,r.id,r.mode(),r.map,r.plan.progressionEligible(),date());}
        // Initial trackers are configured from the validated class before combat starts.
        if(r.arena!=null)for(var f:r.plan.arena())fighters.add(new Fighter(f.id(),f.bot(),f.side()==null?0:f.side().ordinal(),r.plan.settings().streaks()?Set.of(KillstreakTracker.Bonus.RECON):Set.of(),false));
        else for(var f:r.plan.royale())fighters.add(new Fighter(f.id(),f.bot(),f.team(),Set.of(),false));
        r.events=new MilitaryCombatEvents(r.number,r.id,r.mode(),r.arena!=null&&r.arena.rules().individual(),r.plan.settings().difficulty(),catalog,progress,fighters,r.event,r.xpPercent);
        if(r.arena!=null){r.ab=new ArenaCombatBridge(r.arena,r.events);r.effects=new ArenaEffects(r.arena,r.ab,r.events);r.spatialCues=new SpatialCombatCues(r.id,maps.active().orElseThrow().map().bounds());r.projectiles=new ArenaProjectiles(r.id,maps.active().orElseThrow().map().bounds());r.arena.start();for(UUID p:r.left)r.arena.abandon(p);}
        else {r.rb=new RoyaleCombatBridge(r.royale,r.events);r.interactions=new RoyaleInteractions(r.id,maps.active().orElseThrow().map(),r.royale,r.rb,catalog,port,new Random(random.nextLong()),this::emitNotices,r.event.richLoot());r.tactics=new RoyaleTactics(r.royale,maps.active().orElseThrow().map().bounds());r.royale.start();for(UUID p:r.left)emitNotices(r.rb.leave(p,date()));}
        var roster=new HashSet<UUID>();fighters.forEach(f->roster.add(f.id()));r.offlineAvatars=new OfflineAvatars(r.id,r.plan.humans(),roster);r.guns=new GunEventRouter(roster,dimension,new GunEventRouter.Port(){
            public boolean running(){return MilitaryMatchController.this.running();}
            public boolean alive(UUID p){return !r.left.contains(p)&&port.alive(p)&&(r.arena!=null?r.arena.scores().stream().anyMatch(s->s.fighter().id().equals(p)&&s.present()&&s.health()>0):r.royale.view(p).life()==RoyaleMatch.Life.ALIVE);}
            public boolean targetable(UUID p){
                if(r.arena!=null)return alive(p);
                if(r.left.contains(p)||!port.targetable(p))return false;
                var life=r.royale.view(p).life();return life==RoyaleMatch.Life.ALIVE||life==RoyaleMatch.Life.DOWNED;
            }
            public Gun gunForHit(UUID p,String gun){return allowedGun(r,p,gun)?port.gunForHit(p,gun):null;}
            public boolean defending(UUID a,UUID b){return port.defending(a,b);}
            public void notices(List<Notice> n){emitNotices(n);}
            public void enemyGunElimination(UUID actor,String gun)throws IOException{
                if(!r.plan.humans().contains(actor)||!allowedGun(r,actor,gun))return;
                var perk=arenaPerks(r.id,actor,dimension).filter(ArenaPerkProjection::scavenges);
                if(perk.isEmpty())return;
                var snapshot=snapshots.read(actor).orElseThrow(()->new IOException("Missing scavenger survival snapshot"));
                if(!r.id.equals(snapshot.session()))throw new IOException("Scavenger snapshot mismatch");
                port.scavengeAmmo(perk.get(),gun);
            }
        },catalog,r.ab,r.rb);
        for(var fighter:fighters)if(!r.left.contains(fighter.id()))equip(r,fighter.id());
        r.bots=new BotMatchRuntime(r.id,r.arena,r.royale,r.plan.settings().difficulty(),port,new Random(random.nextLong()));
        r.bots.onRespawn(fighter->equip(r,fighter));
        r.bots.respawnAllowed(fighter->!r.presence.offline(fighter));
        if(r.spatialCues!=null)r.bots.smokeVisibility((a,b)->r.spatialCues.obscures(r.id,r.elapsed(),a,b));
        maps.start(r.id);lifecycle.start(r.id);r.started=true;port.onStart(r.id);r.bots.projectLives();projectHumanLives(r);
    }
    private void spawnReplacements(Run r)throws IOException{
        for(UUID player:r.plan.humans().stream().sorted().toList()){
            if(!r.presence.offline(player)||r.left.contains(player)||r.replacementAttempts.contains(player))continue;
            var lease=r.offlineAvatars.get(player);if(lease.isEmpty())continue;
            var scores=r.arena.scores();
            if(scores.size()>=100||scores.stream().filter(s->s.fighter().bot()).count()>=administration.policy().maxBots())continue;
            var human=scores.stream().filter(s->s.fighter().id().equals(player)&&s.present()).findFirst().orElse(null);if(human==null)continue;
            UUID bot=lease.get().entity();r.replacementAttempts.add(player);r.replacements.put(player,bot);
            // Record the lease before native mutation so recovery can discard even a partial spawn.
            if(!port.spawnReplacement(r.id,player,bot,human.fighter().side())){r.replacements.remove(player);continue;}
            r.arena.addReplacement(player,bot);
            r.events.addReplacement(new Fighter(bot,true,human.fighter().side()==null?0:human.fighter().side().ordinal(),Set.of(),false));
            equip(r,bot);r.guns.addReplacement(bot);r.bots.addReplacement(bot);r.bots.projectLife(bot);
        }
    }
    private void removeReplacement(Run r,UUID player)throws IOException{
        UUID bot=r.replacements.get(player);if(bot==null)return;
        // Revoke routing before touching native entities. Keep lease on failure for idempotent retry.
        if(r.guns!=null)r.guns.removeReplacement(bot);
        if(r.bots!=null)r.bots.removeReplacement(bot);
        port.discardReplacement(r.id,player,bot);
        if(r.arena!=null&&r.arena.replacement(bot)&&!faulty){r.effects.removeReplacement(bot);r.arena.removeReplacement(player,bot);r.events.removeReplacement(bot);}
        r.equipped.remove(bot);r.replacements.remove(player);
    }
    private static boolean allowedGun(Run r,UUID fighter,String gun){return (r.plan.settings().allowedWeapons().isEmpty()||r.plan.settings().allowedWeapons().contains(gun))&&(r.arena==null||Optional.ofNullable(r.equipped.get(fighter)).map(k->k.allows(gun)).orElse(false));}
    public void tick()throws IOException{
        thread();if(run==null||faulty)return;Run r=run;try{
            var phase=lifecycle.active().orElseThrow().phase();
            if(phase!=GameCoordinator.Phase.INTRO&&phase!=GameCoordinator.Phase.RUNNING)return;
            if(!r.finished()){
                r.presence.advance();
                // No humans online: stop rather than farm an empty instance. Offline snapshots stay pending.
                if(!r.presence.hasConnected(r.left)){maps.freeze(r.id);lifecycle.abort(r.id);run=null;return;}
                for(UUID p:r.presence.expired(r.left)){leave(r.id,p);if(run!=r||r.finished())break;}
                if(run!=r)return;
            }
            // Avoid equipping offline players; introduction waits for resume or expiry.
            if(phase==GameCoordinator.Phase.INTRO){if(!r.presence.waiting(r.left)&&port.introductionReady(r.id)&&--r.intro==0)startRun(r);return;}
            if(!r.finished()){
                if(r.royale!=null)for(UUID p:r.plan.humans())if(r.presence.offline(p)&&!r.left.contains(p))r.offlineAvatars.park(p,r.royale.view(p),port);
                if(r.arena!=null)spawnReplacements(r);
                Frame f=port.frame(r.id);
                if(r.arena!=null){var positions=new HashMap<>(f.positions());positions.keySet().removeIf(p->r.presence.offline(p)||!r.arena.contains(p));
                    f=new Frame(f.occupancy().stream().map(ids->{var copy=new HashSet<>(ids);copy.removeIf(p->r.presence.offline(p)||!r.arena.contains(p));return Set.copyOf(copy);}).toList(),positions);}
                r.hudPositions=f.positions();
                if(r.arena!=null)emitNotices(r.ab.tick(f.occupancy(),date()));else{for(var v:r.royale.scores()){var pos=f.positions().get(v.fighter().id());if(pos!=null&&(!r.presence.offline(v.fighter().id())||r.offlineAvatars.body(v.fighter().id())))r.royale.move(v.fighter().id(),pos);}for(var revive:r.royale.activeRevives().entrySet()){
                    if(r.plan.humans().contains(revive.getKey())&&!port.verifyRoyaleRevive(r.id,revive.getKey(),revive.getValue()))
                        r.royale.cancelRevive(revive.getKey());
                }
                emitNotices(r.rb.tick(date()));if(!r.finished())r.interactions.tick(date());}
                if(!r.finished()&&r.projectiles!=null){
                    var impacts=r.projectiles.tick(r.id,r.elapsed(),(a,b)->port.projectileTrace(r.id,a,b),token->r.effects.pendingCommand(token).isPresent());
                    for(var impact:impacts){if(r.finished())break;resolveArenaCommand(r.id,impact.command().token(),port.projectileTargets(r.id,impact),ArenaProjectiles.block(impact.position()));}
                    if(!r.finished())port.projectileVisuals(r.id,r.projectiles.flights());
                }
                if(!r.finished())r.bots.advance();
                if(r.effects!=null)r.effects.cleanup();
                if(r.spatialCues!=null&&!r.finished()){var cues=r.spatialCues.tick(r.id,r.elapsed());if(!cues.isEmpty())port.arenaCues(r.id,cues);}
                if(r.royale!=null)for(UUID p:r.plan.humans())if(r.presence.offline(p)&&!r.left.contains(p))r.offlineAvatars.project(p,r.royale.view(p),port);
                if(!r.finished())projectHumanLives(r);
                port.onTick(r.id,r.arena==null?List.of():r.arena.scores(),r.royale==null?List.of():r.royale.scores());
            }
            if(r.finished()){r.normalFinish=true;maps.freeze(r.id);lifecycle.finish(r.id);run=null;}
        }catch(IOException|RuntimeException e){faulty=true;throw e;}
    }
    private void emitNotices(List<Notice> notices){
        Run r=run;if(r!=null)for(var n:notices)if(r.plan.humans().contains(n.actor())&&!r.left.contains(n.actor())){
            var queue=r.hudNotices.computeIfAbsent(n.actor(),ignored->new ArrayDeque<>());if(queue.size()==128)queue.removeFirst();queue.addLast(n);
        }
        port.notices(notices);
    }
    /** Trusted server projection only; each viewer drains only their personal notices. */
    public Optional<GamesWire.Hud> hud(UUID viewer){
        thread();if(!running()||!run.plan.humans().contains(viewer)||run.left.contains(viewer)||run.presence.offline(viewer))return Optional.empty();Run r=run;
        var queue=r.hudNotices.get(viewer);var notices=queue==null?List.<Notice>of():List.copyOf(queue);
        var ammo=port.hudAmmo(viewer);
        var view=r.arena!=null?HudMatchViews.arena(r.arena,r.events,viewer,r.hudPositions,ammo,notices):HudMatchViews.royale(r.royale,r.events,viewer,r.hudPositions,ammo,notices);
        ArenaIntel intel=ArenaIntel.NONE;
        if(r.effects!=null&&view.health()>0&&r.equipped.containsKey(viewer)&&port.alive(viewer)&&r.hudPositions.containsKey(viewer)){
            var radar=r.effects.radar(viewer);
            var scan=r.scans.get(viewer);
            intel=new ArenaIntel(radar.jammed(),radar.advanced(),ArenaIntel.project(radar.enemies().stream().filter(port::alive).collect(java.util.stream.Collectors.toSet()),r.hudPositions),
                scan==null?List.of():scan.view(view.deaths(),r.elapsed()));
        }
        if(queue!=null)queue.clear();return Optional.of(new GamesWire.Hud(r.id,view,r.effects==null?CombatFeedback.Status.NONE:r.effects.feedback(viewer),intel));
    }
    /** Trusted server adapter only. Re-query on each action; never cache across lives or sessions. */
    public Optional<ArenaPerkProjection> arenaPerks(UUID session,UUID fighter,String physicalDimension){
        thread();if(session==null||fighter==null||!dimension.equals(physicalDimension)||!running()
                ||!run.id.equals(session)||run.effects==null||run.left.contains(fighter)||run.released.contains(fighter)
                ||run.presence.offline(fighter)||!run.equipped.containsKey(fighter)||!port.alive(fighter))return Optional.empty();
        return run.effects.perkProjection(session,fighter);
    }
    /** Gate for native player-originated actions. The physical session must come from
     * the mounted instance and a current registered player, never a packet or tag. */
    public EquipmentIsolation.State equipmentState(UUID player,UUID physicalSession,String physicalDimension)throws IOException{
        thread();Objects.requireNonNull(player);Objects.requireNonNull(physicalDimension);
        var state=lifecycle.equipmentState(player,physicalSession,dimension.equals(physicalDimension));
        if(state==EquipmentIsolation.State.NORMAL&&scoped(player,physicalDimension))return EquipmentIsolation.State.LOCKED;
        if(state!=EquipmentIsolation.State.MATCH)return state;
        return humanLife(physicalSession,player,physicalDimension).filter(HumanLifeProjection::canFight).isPresent()
            ?EquipmentIsolation.State.MATCH:EquipmentIsolation.State.LOCKED;
    }
    public boolean scoped(UUID id,String dim){thread();if(dimension.equals(dim))return true;if(run==null||id==null)return false;return !run.released.contains(id)&&(run.plan.humans().contains(id)||run.replacements.containsValue(id)||run.plan.arena().stream().anyMatch(f->f.id().equals(id))||run.plan.royale().stream().anyMatch(f->f.id().equals(id)));}
    public boolean shot(UUID id,String dim,String gun)throws IOException{thread();if(!running()||run.presence.offline(id)||!allowedGun(run,id,gun))return false;try{return run.guns.shot(id,dim,gun,date());}catch(IOException|RuntimeException e){faulty=true;throw e;}}
    /** Native hit entry point. Body targets need agreement between the live physical registry
     * and the current model lease. Direct hits against a disconnected player are never accepted. */
    public int hitPhysical(UUID projectile,UUID a,String ad,UUID target,String td,boolean body,String gun,int damage,boolean head,long tick)throws IOException{
        thread();if(!running()||a==null||target==null||!dimension.equals(ad)||!dimension.equals(td))return 0;
        UUID victim=target;
        if(body){
            var expected=royaleBodyOwner(run.id,target);if(expected.isEmpty())return 0;
            try{if(!expected.equals(port.physicalRoyaleBodyOwner(run.id,target)))return 0;}
            catch(IOException|RuntimeException e){faulty=true;throw e;}
            victim=expected.orElseThrow();
        }else if(run.presence.offline(target))return 0;
        return hit(projectile,a,ad,victim,td,gun,damage,head,tick);
    }
    public int hit(UUID projectile,UUID a,String ad,UUID b,String bd,String gun,int damage,boolean head,long tick)throws IOException{thread();if(!running()||run.presence.offline(a)||(run.presence.offline(b)&&(run.arena!=null||!run.offlineAvatars.body(b))))return 0;try{int dealt=run.guns.hit(projectile,a,ad,b,bd,gun,damage,head,tick,date());if(dealt>0){run.bots.projectLife(b);var human=humanLife(run.id,b,dimension);if(human.isPresent())port.projectHumanLife(human.get());if(run.royale!=null&&run.presence.offline(b))run.offlineAvatars.project(b,run.royale.view(b),port);}return dealt;}catch(IOException|RuntimeException e){faulty=true;throw e;}}
    /** Authenticated intent only: no position, damage, targets or reward comes from the client. */
    public boolean arenaAction(UUID actor,GamesWire.ArenaAction request)throws IOException{
        thread();if(!running()||run.arena==null||!run.id.equals(request.session())||!run.plan.humans().contains(actor)||run.left.contains(actor)||run.presence.offline(actor))return false;
        Run r=run;var score=r.arena.scores().stream().filter(s->s.fighter().id().equals(actor)).findFirst().orElseThrow();
        if(!score.present()||score.health()<=0||!port.alive(actor)||score.deaths()!=request.deaths()||request.tick()>r.elapsed()||r.elapsed()-request.tick()>20||request.tick()<=r.lastActionHudTick.getOrDefault(actor,-1L))return false;
        var kit=r.equipped.get(actor);if(kit==null)return false;
        ArenaEffects.WorldAction worldAction=null;
        switch(request.kind()){
            case OFFENSIVE->{if(!r.effects.offensiveReady(actor))return false;worldAction=ArenaEffects.WorldAction.valueOf(kit.offensive().orElseThrow().name());}
            case TACTICAL->{if(!r.effects.tacticalReady(actor))return false;var type=kit.tactical().orElseThrow();if(type==MilitaryEquipment.Tactical.HEARTBEAT){if(!r.effects.heartbeatReady(actor)||!r.hudPositions.containsKey(actor))return false;}else if(type!=MilitaryEquipment.Tactical.STIM)worldAction=ArenaEffects.WorldAction.valueOf(type.name());}
            case BONUS->{if(request.bonus()==KillstreakTracker.Bonus.NUKE||!kit.streaks()||r.events.available(actor,request.bonus())==0)return false;worldAction=switch(request.bonus()){case AIRSTRIKE->ArenaEffects.WorldAction.AIRSTRIKE;case CARE_PACKAGE->ArenaEffects.WorldAction.CARE_PACKAGE;default->null;};}
        }
        try{
            if(!port.arenaActionAllowed(r.id,actor,request.kind(),worldAction,request.bonus()))return false;
            r.lastActionHudTick.put(actor,request.tick());
            Optional<ArenaEffects.Command> command=switch(request.kind()){
                case OFFENSIVE->Optional.of(r.effects.offensive(actor));
                case TACTICAL->{
                    if(kit.tactical().orElseThrow()==MilitaryEquipment.Tactical.HEARTBEAT){
                        var known=new HashSet<UUID>();for(var member:r.arena.scores())if(member.present()&&member.health()>0&&port.alive(member.fighter().id()))known.add(member.fighter().id());
                        var targets=r.effects.heartbeat(actor,ArenaIntel.nearby(actor,r.hudPositions,known));
                        r.scans.put(actor,new ArenaIntel.Scan(score.deaths(),r.elapsed()+40,ArenaIntel.project(targets,r.hudPositions)));
                        yield Optional.empty();
                    }
                    yield r.effects.tactical(actor);
                }
                case BONUS->{var result=r.effects.bonus(actor,request.bonus(),date());emitNotices(result.notices());yield result.command();}
            };
            if(command.isPresent()){
                var c=command.orElseThrow();var flight=ArenaProjectiles.supported(c.action())?port.projectileLaunch(r.id,c):Optional.<ArenaProjectiles.Launch>empty();
                if(flight.isEmpty())port.launchArenaCommand(r.id,c);
                else {var f=flight.orElseThrow();if(!r.projectiles.launch(r.id,r.elapsed(),c,f.origin(),f.motion(),f.lifetime(),f.contactEnds()))throw new IOException("Invalid physical projectile launch");}
            }
            if(!r.finished())r.bots.projectLife(actor);
            return true;
        }catch(IOException|RuntimeException e){faulty=true;throw e;}
    }
    /** Native line-of-sight guard, in addition to world collisions. */
    /** Read-only objective state for the trusted native arena adapter. No client authority. */
    public Optional<GasZone.View> royaleGas(UUID session){
        thread();return running()&&run.id.equals(session)&&run.royale!=null?Optional.of(run.royale.gas()):Optional.empty();
    }
    public List<DominationPoint.State> dominationObjectives(UUID session){
        thread();
        if(!running()||!run.id.equals(session)||run.arena==null||run.arena.rules().objectives()==0)return List.of();
        return run.arena.objectives();
    }
    public boolean smokeObscures(UUID session,BotBrain.Pos from,BotBrain.Pos to){thread();return running()&&run.id.equals(session)&&run.spatialCues!=null&&run.spatialCues.obscures(session,run.elapsed(),from,to);}
    /** Trusted physical callback; expired or already resolved tokens are ignored. */
    public boolean resolveArenaCommand(UUID session,UUID token,Set<UUID> targets)throws IOException{
        return resolveArenaCommand(session,token,targets,null);
    }
    /** Location is supplied by the trusted physical adapter, never a packet. */
    public boolean resolveArenaCommand(UUID session,UUID token,Set<UUID> targets,ArenaDefinition.Block location)throws IOException{
        thread();if(!running()||run.effects==null||!run.id.equals(session))return false;Run r=run;
        var command=r.effects.pendingCommand(token);if(command.isEmpty()||command.orElseThrow().action()==ArenaEffects.WorldAction.CARE_PACKAGE)return false;
        var known=r.arena.scores().stream().map(s->s.fighter().id()).collect(java.util.stream.Collectors.toSet());
        if(targets==null||targets.size()>64||!known.containsAll(targets))return false;
        if(location!=null&&!r.spatialCues.acceptsLocation(session,location))return false;
        if(command.orElseThrow().action()==ArenaEffects.WorldAction.TROPHY&&location==null)return false;
        var eligible=targets.stream().filter(p->!r.presence.offline(p)&&r.arena.contains(p)).collect(java.util.stream.Collectors.toSet());
        try{var resolved=r.effects.resolve(token,eligible,date(),location);emitNotices(resolved.notices());for(UUID target:eligible)r.bots.projectLife(target);if(location!=null&&!r.finished()&&!resolved.intercepted()){var cues=r.spatialCues.resolved(session,r.elapsed(),location,command.orElseThrow().action());if(!cues.isEmpty())port.arenaCues(session,cues);}return true;}catch(IOException|RuntimeException e){faulty=true;throw e;}
    }
    /** Native adapter is responsible for crate proximity, ownership and physical removal. */
    public boolean claimArenaCare(UUID session,UUID actor,UUID token)throws IOException{
        thread();if(!running()||run.effects==null||!run.id.equals(session))return false;Run r=run;
        var command=r.effects.pendingCommand(token);if(r.presence.offline(actor)||command.isEmpty()||!command.orElseThrow().owner().equals(actor)||command.orElseThrow().action()!=ArenaEffects.WorldAction.CARE_PACKAGE)return false;
        try{emitNotices(r.effects.claimCarePackage(actor,token,random,date()).notices());return true;}catch(IOException|RuntimeException e){faulty=true;throw e;}
    }
    /** Trusted server entry points: authenticate the sender and validate physical context in Port. */
    private Run royaleRun(UUID session){thread();return running()&&run.id.equals(session)&&run.interactions!=null?run:null;}
    @FunctionalInterface private interface RoyaleAction {boolean apply(Run r)throws IOException;}
    private boolean royaleAction(UUID session,UUID actor,RoyaleAction action)throws IOException{
        Run r=royaleRun(session);if(r==null||r.presence.offline(actor)||r.left.contains(actor))return false;
        try{return action.apply(r);}catch(IOException|RuntimeException e){faulty=true;throw e;}
    }
    public boolean royalePlate(UUID session,UUID actor)throws IOException{
        return royaleAction(session,actor,r->r.plan.humans().contains(actor)&&port.alive(actor)&&r.royale.startPlate(actor));
    }
    public boolean royaleRevive(UUID session,UUID helper,UUID target)throws IOException{
        return royaleAction(session,helper,r->r.plan.humans().contains(helper)&&target!=null&&!r.presence.offline(target)
            &&r.royale.scores().stream().anyMatch(v->v.fighter().id().equals(target))
            &&port.verifyRoyaleRevive(session,helper,target)&&r.royale.beginRevive(helper,target));
    }
    public boolean royaleBusy(UUID session,UUID actor){
        Run r=royaleRun(session);return r!=null&&r.royale.actionBusy(actor);
    }
    public Set<ArenaDefinition.Block> royaleChests(UUID session){Run r=royaleRun(session);return r==null?Set.of():r.interactions.chestLocations();}
    public List<RoyaleInteractions.VisibleDrop> royaleDrops(UUID session,UUID actor){Run r=royaleRun(session);return r==null?List.of():r.interactions.visibleDrops(actor);}
    public Optional<RoyaleInteractions.ContractView> royaleContractView(UUID session,UUID actor){Run r=royaleRun(session);return r==null?Optional.empty():r.interactions.contractView(actor);}
    public boolean royalePing(UUID session,UUID actor,RoyaleTactics.Kind kind,ArenaDefinition.Block location)throws IOException{
        return royaleAction(session,actor,r->r.plan.humans().contains(actor)&&kind!=null&&location!=null&&r.tactics.ping(actor,kind,location,port.verifyRoyalePing(session,actor,kind,location)));
    }
    public Optional<RoyaleTactics.View> royaleTactics(UUID session,UUID viewer){Run r=royaleRun(session);if(r==null||!r.plan.humans().contains(viewer)||r.left.contains(viewer))return Optional.empty();return Optional.of(r.tactics.view(viewer));}
    public boolean openRoyaleChest(UUID session,UUID actor,ArenaDefinition.Block location)throws IOException{return royaleAction(session,actor,r->r.interactions.openChest(actor,location,date()));}
    public boolean royalePurchase(UUID session,UUID actor,ArenaDefinition.Block location,RoyaleEconomy.Purchase purchase)throws IOException{return royaleAction(session,actor,r->{boolean ok=r.interactions.purchase(actor,location,purchase);if(ok&&purchase==RoyaleEconomy.Purchase.UAV)r.tactics.activateUav(actor);return ok;});}
    public boolean royaleOffer(UUID session,UUID actor,ArenaDefinition.Block location,String item,boolean attachment)throws IOException{return royaleAction(session,actor,r->r.interactions.offer(actor,location,item,attachment));}
    public boolean royaleBuyback(UUID session,UUID actor,ArenaDefinition.Block location,UUID target)throws IOException{return royaleAction(session,actor,r->!r.presence.offline(target)&&r.interactions.buyback(actor,location,target));}
    public boolean royaleContract(UUID session,UUID actor,ArenaDefinition.Block location,RoyaleEconomy.ContractType type)throws IOException{return royaleAction(session,actor,r->r.interactions.startContract(actor,location,type));}
    public boolean royaleClaimDrop(UUID session,UUID actor,UUID drop,MatchLoadouts.Selection selection)throws IOException{return royaleAction(session,actor,r->{
        MatchLoadouts.Kit k=null;
        if(selection!=null){if(!r.plan.humans().contains(actor))return false;try{var base=kit(r,actor,selection);k=new MatchLoadouts.Kit(base.name(),base.guns(),base.perks(),base.offensive(),base.tactical(),Set.of(),false,false);}catch(IllegalStateException|IllegalArgumentException ex){return false;}}
        return r.interactions.claimDrop(actor,drop,k);
    });}
    private void departRun(UUID p,UUID id)throws IOException{
        Run r=require(id);removeReplacement(r,p);if(r.offlineAvatars!=null)r.offlineAvatars.discard(p,port);if(!r.left.contains(p)){if(r.started&&!r.finished()){if(r.arena!=null)r.arena.abandon(p);else emitNotices(r.rb.leave(p,date()));}r.left.add(p);if(r.started&&r.finished())r.normalFinish=true;}port.depart(p,id);
    }
    public boolean leave(UUID id,UUID p)throws IOException{Run r=require(id);if(faulty)throw new IllegalStateException("Recovery required");try{if(r.started&&r.finished()){tick();return lifecycle.recoverLogin(p);}boolean ok=lifecycle.leave(id,p);if(lifecycle.active().isEmpty())run=null;else if(ok){maps.releasePlayer(r.id,p);r.released.add(p); }return ok;}catch(IOException|RuntimeException e){faulty=true;throw e;}}
    /** Only the current authenticated listener can signal disconnect via the runtime binding. */
    public void disconnect(UUID p){thread();if(run!=null&&!run.left.contains(p)&&run.presence.disconnect(p)){
        run.scans.remove(p);run.hudNotices.remove(p);if(run.effects!=null)run.effects.disconnect(p);
        if(run.started&&!run.finished()){if(run.royale!=null)run.royale.disconnect(p);run.offlineAvatars.reserve(p,run.royale!=null?OfflineAvatars.Kind.ROYALE_BODY:OfflineAvatars.Kind.ARENA_RESERVATION);}
    }}
    public ServerMatchLifecycle.LoginDisposition login(UUID p)throws IOException{thread();
        if(faulty&&run!=null)return ServerMatchLifecycle.LoginDisposition.BLOCKED;
        try{var d=lifecycle.admitLogin(p);
            if(d==ServerMatchLifecycle.LoginDisposition.RESUMED&&run!=null){removeReplacement(run,p);run.replacementAttempts.remove(p);if(run.offlineAvatars!=null)run.offlineAvatars.discard(p,port);run.presence.reconnect(p);}
            if(d==ServerMatchLifecycle.LoginDisposition.NORMAL){if(run==null||!run.opened.contains(p))closeOrphan(p);if(run!=null&&run.left.contains(p)){maps.releasePlayer(run.id,p);run.released.add(p);}}return d;
        }catch(IOException|RuntimeException e){if(run!=null)faulty=true;throw e;}
    }
    /** Reserved identity; combat admission requires successful server-side spawn and registration. */
    public Optional<UUID> replacementIdentity(UUID session,UUID player){thread();if(!running()||!run.id.equals(session)||run.arena==null||!run.presence.offline(player)||run.left.contains(player))return Optional.empty();return run.offlineAvatars.get(player).filter(l->l.kind()==OfflineAvatars.Kind.ARENA_RESERVATION).map(OfflineAvatars.Lease::entity);}
    /** Trusted server adapter: map a physical BR body to the original fighter only while its exact lease is active. */
    /** Trusted server roster for the physical frame adapter. Never expose as a client request. */
    public List<PhysicalMatchFrame.Member> physicalRoster(UUID session){
        thread();if(!running()||!run.id.equals(session))return List.of();Run r=run;
        var members=new ArrayList<PhysicalMatchFrame.Member>();
        if(r.arena!=null){for(var s:r.arena.scores()){
            UUID p=s.fighter().id();if(!s.present()||r.left.contains(p)||r.presence.offline(p))continue;
            members.add(new PhysicalMatchFrame.Member(p,p,s.fighter().bot()?PhysicalMatchFrame.Kind.BOT:PhysicalMatchFrame.Kind.PLAYER,s.health()>0?BotBrain.Life.ALIVE:BotBrain.Life.INACTIVE,s.health(),r.arena.rules().maxHealth(),0));
        }}else for(var s:r.royale.scores()){
            UUID p=s.fighter().id();if(r.left.contains(p)||s.life()==RoyaleMatch.Life.LEFT)continue;
            var life=switch(s.life()){case ALIVE->BotBrain.Life.ALIVE;case DOWNED->BotBrain.Life.DOWNED;default->BotBrain.Life.INACTIVE;};
            if(r.presence.offline(p)){
                if(life==BotBrain.Life.INACTIVE||!r.offlineAvatars.body(p))continue;
                UUID body=r.offlineAvatars.get(p).orElseThrow().entity();members.add(new PhysicalMatchFrame.Member(p,body,PhysicalMatchFrame.Kind.BODY,life,s.health(),100,s.armor()));
            }else members.add(new PhysicalMatchFrame.Member(p,p,s.fighter().bot()?PhysicalMatchFrame.Kind.BOT:PhysicalMatchFrame.Kind.PLAYER,life,s.health(),100,s.armor()));
        }
        return List.copyOf(members);
    }
    /** Trusted server adapter. No projection for absent, foreign, or non-human fighters. */
    public Optional<HumanLifeProjection> humanLife(UUID session,UUID player,String physicalDimension){
        thread();if(!dimension.equals(physicalDimension)||player==null||!running()||!run.id.equals(session))return Optional.empty();
        return physicalRoster(session).stream().filter(m->m.kind()==PhysicalMatchFrame.Kind.PLAYER&&m.fighter().equals(player)).findFirst().map(m->humanProjection(run,m));
    }
    private HumanLifeProjection humanProjection(Run r,PhysicalMatchFrame.Member member){
        boolean ready=r.arena!=null&&member.life()==BotBrain.Life.INACTIVE&&r.arena.scores().stream().anyMatch(s->s.fighter().id().equals(member.fighter())&&s.respawnAt()>=0&&r.elapsed()>=s.respawnAt());
        return HumanLifeProjection.from(r.id,r.plan.settings().mode(),member,ready);
    }
    private void projectHumanLives(Run r)throws IOException{
        for(var member:physicalRoster(r.id))if(member.kind()==PhysicalMatchFrame.Kind.PLAYER)port.projectHumanLife(humanProjection(r,member));
    }
    public Optional<UUID> royaleBodyOwner(UUID session,UUID entity){thread();if(!running()||!run.id.equals(session)||run.royale==null)return Optional.empty();return run.plan.humans().stream().filter(p->run.presence.offline(p)&&!run.left.contains(p)&&run.offlineAvatars.body(p)&&(run.royale.view(p).life()==RoyaleMatch.Life.ALIVE||run.royale.view(p).life()==RoyaleMatch.Life.DOWNED)&&run.offlineAvatars.get(p).orElseThrow().entity().equals(entity)).findFirst();}
    private void quiesceRun(UUID id)throws IOException{
        Run r=run;
        // A snapshot capture may fail before prepareRun assigns an id or mounts any world.
        if(r==null||r.id==null)return;
        if(!r.id.equals(id))throw new IllegalStateException("Stale quiesce");
        if(maps.active().isPresent())maps.freeze(id);
        if(r.spatialCues!=null)r.spatialCues.close();
        if(r.projectiles!=null)r.projectiles.close();
        port.quiesce(id);
    }
    private void cleanupRun(UUID id)throws IOException{
        if(run!=null&&run.id==null)return; // No map or native preparation was attempted.
        if(run!=null&&!id.equals(run.id))throw new IllegalStateException("Stale cleanup");
        // Called after survival restoration attempts; retain session lock until profile and map cleanup succeed.
        Run r=run;if(r!=null){if(r.id!=null&&!r.id.equals(id))throw new IllegalStateException("Stale cleanup");
            for(UUID p:List.copyOf(r.replacements.keySet()))removeReplacement(r,p);
            if(r.ab!=null)emitNotices(r.ab.flush());if(r.rb!=null)emitNotices(r.rb.flush());
            if(r.normalFinish){if(r.ab!=null)emitNotices(r.ab.finishRewards(date()));else emitNotices(r.rb.finishRewards(date()));}
            for(UUID p:r.opened.stream().sorted().toList()){
                var old=store.read(p);if(old.isEmpty()||old.get().active()==null)continue;var m=old.get();if(!m.active().id().equals(id))throw new IOException("Profile belongs to another match");
                MilitaryStatistics.Report report;
                if(r.normalFinish)report=r.ab!=null?r.ab.report(r.number,id,p,r.map,clock.instant(),r.plan.progressionEligible()):r.rb.report(r.number,id,p,r.map,clock.instant(),r.plan.progressionEligible());
                else report=new MilitaryStatistics.Report(r.number,id,p,r.mode(),r.map,clock.instant(),r.elapsed(),r.left.contains(p)?MilitaryStatistics.Outcome.LEFT:MilitaryStatistics.Outcome.INTERRUPTED,r.plan.progressionEligible(),OptionalInt.empty(),r.events==null?MilitaryStatistics.Counts.empty():r.events.counts(p),r.events==null?0:r.events.bestStreak(p),r.events==null?Map.of():r.events.extra(p).weapons(),0,0);
                progress.finish(report);
            }
        }
        port.cleanup(id);maps.cleanup(id);
    }
    public void recover()throws IOException{thread();if(run==null){faulty=false;return;}try{var s=lifecycle.active();if(s.isPresent()){if(maps.active().isPresent())maps.freeze(s.get().id());lifecycle.abort(s.get().id());}run=null;faulty=false;}catch(IOException|RuntimeException e){faulty=true;throw e;}}
    /** Native event adapters must stop routing combat on failure, even if the
     * exception occurred before entering the model. Recovery runs outside the event. */
    public void requestRecovery(){thread();if(run!=null)faulty=true;}
    public boolean faulty(){thread();return faulty;}
}
