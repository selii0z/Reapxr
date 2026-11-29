package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import java.io.IOException;
import java.util.*;
import java.util.function.Supplier;

/** Arena PvP port for the native trial only (deathmatch and domination). Reuses the existing match controller
 * and its single tick loop. The fixture still supplies the dedicated workspace, entity
 * registration, event guards and trustworthy combat/respawn observations.
 * BR is experimental: human chest loot and ammo purchases; ground buyback and experimental offline-body handoff. */
public final class MinecraftDeathmatchTrialPort implements MilitaryMatchController.Port {
    public interface Services extends MinecraftPvpTrialSession.Hooks, MinecraftSessionProjection.Controls {
        /** Resolve metadata from a trusted native weapon event, not the client or a guessed gun. */
        MilitaryCombatEvents.Gun gunForHit(LivingEntity actor,String gun);
        /** Compute a candidate from the current real world; no client-supplied coordinates. */
        SafeSpawnSelector.Candidate candidate(UUID session,UUID fighter,String id,ArenaDefinition.Block spawn)throws IOException;
    }
    private final ServerLevel level;
    private final Supplier<MilitaryMatchController> controller;
    private final Services services;
    private final MinecraftPvpTrialSession session;
    private final MinecraftWorldPort world;
    private MinecraftSessionProjection projection;
    private boolean royale;
    private boolean aerialTrialEnabled;
    private MinecraftRoyaleTrialDescent descent;
    /** Opt-in only for the dedicated trial or a native test. */
    public void enableAerialTrial(){
        if(!level.getServer().isSameThread()||id!=null)throw new IllegalStateException("Cannot change active deployment");
        aerialTrialEnabled=true;
    }
    private MinecraftRoyaleBodyPort bodies;
    private MinecraftRoyaleTrialReconnect reconnect;
    private Map<UUID,Integer> royaleTeams=Map.of();
    private record Buyback(UUID buyer,UUID target,ArenaDefinition.Block spawn){}
    private Buyback pendingBuyback;
    private MinecraftRoyaleTrialLoot loot;
    private final SurvivalSnapshotStore snapshots;
    private final ArmoryCatalog catalog;
    private UUID id;
    private ArenaDefinition.Bounds bounds;
    private MinecraftTrialRespawns respawns;
    private Map<String,ArenaDefinition.Block> candidates=Map.of();

    public MinecraftDeathmatchTrialPort(ServerLevel level,ArenaSessionManager maps,
            Supplier<MilitaryMatchController> controller,SurvivalSnapshotStore snapshots,
            MinecraftModSlotRegistry slots,ArmoryCatalog catalog,Services services) {
        this.level=Objects.requireNonNull(level);this.controller=Objects.requireNonNull(controller);
        this.services=Objects.requireNonNull(services);
        this.snapshots=Objects.requireNonNull(snapshots);this.catalog=Objects.requireNonNull(catalog);
        session=new MinecraftPvpTrialSession(level,maps,()->controller().active(),snapshots,slots,catalog,services);
        world=new MinecraftWorldPort(level.getServer(),new MinecraftPlayerSnapshot(new MinecraftSurvivalState(slots)),session);
    }
    private MilitaryMatchController controller(){return Objects.requireNonNull(controller.get(),"Controller not bound");}
    private void scope(UUID requested)throws IOException{
        if(!level.getServer().isSameThread()||id==null||!id.equals(requested))throw new IOException("Foreign deathmatch session");
    }
    @Override public boolean legacyGameActive(){return world.legacyGameActive();}
    @Override public byte[] capture(UUID player)throws IOException{return world.capture(player);}
    @Override public void configure(UUID requested,GamesLobby.Plan plan,ArenaDefinition map)throws IOException{
        if(id!=null)throw new IOException("Previous native match pending cleanup");
        if(!Set.of(MapRotation.Variant.TEAM,MapRotation.Variant.INDIVIDUAL,
                MapRotation.Variant.DOMINATION,MapRotation.Variant.GRANDE_DOMINATION,MapRotation.Variant.BR).contains(plan.settings().variant())
                ||!map.variants().contains(plan.settings().variant()))
            throw new IOException("Only compatible arena PvP trial modes are wired");
        id=requested;bounds=map.bounds();royale=plan.settings().variant()==MapRotation.Variant.BR;
        var teams=new HashMap<UUID,Integer>();for(var f:plan.royale())teams.put(f.id(),f.team());
        royaleTeams=Map.copyOf(teams);
        descent=royale&&aerialTrialEnabled?new MinecraftRoyaleTrialDescent(level,map,plan):null;
        session.configure(id,plan,map,binding->new MinecraftTrialBotBinding(level,id,map,plan,controller(),this::entity,binding));
        reconnect=royale?new MinecraftRoyaleTrialReconnect(level,id,map,snapshots):null;
        bodies=royale?new MinecraftRoyaleBodyPort(id,new MinecraftRoyaleBodies(level,bounds,reconnect)):null;
        projection=new MinecraftSessionProjection(id,level,map,plan,controller(),session.botBridge(id),bodies,services);
        var next=new LinkedHashMap<String,ArenaDefinition.Block>();
        for(int i=0;i<map.spawns().size();i++)next.put("spawn_"+i,map.spawns().get(i));
        candidates=Map.copyOf(next);
        respawns=royale?null:new MinecraftTrialRespawns(level,map,plan,this::entity);
        loot=royale?new MinecraftRoyaleTrialLoot(level,id,map,snapshots,catalog,this::entity):null;
    }
    @Override public void prepare(GameCoordinator.Session s)throws IOException{scope(s.id());world.prepare(s);}
    @Override public void enter(UUID player,UUID requested)throws IOException{scope(requested);world.enter(player,requested);}
    @Override public boolean restoreAndPersist(UUID player,byte[] payload)throws IOException{return world.restoreAndPersist(player,payload);}
    @Override public boolean resume(UUID player,UUID requested)throws IOException{scope(requested);return world.resume(player,requested);}
    @Override public void depart(UUID player,UUID requested)throws IOException{scope(requested);world.depart(player,requested);}
    @Override public void quiesce(UUID requested)throws IOException{if(id!=null){scope(requested);world.quiesce(requested);}}
    @Override public void cleanup(UUID requested)throws IOException{
        if(id==null)return;scope(requested);
        if(loot!=null)loot.cleanup();
        world.cleanup(requested);
        projection=null;candidates=Map.of();bounds=null;respawns=null;loot=null;bodies=null;reconnect=null;descent=null;royaleTeams=Map.of();pendingBuyback=null;royale=false;id=null;
    }
    @Override public void cleanupOrphans()throws IOException{world.cleanupOrphans();}
    @Override public Map<UUID,GasZone.Position> royaleSpawns(UUID requested,GamesLobby.Plan plan,ArenaDefinition map)throws IOException{
        scope(requested);if(!royale||plan.settings().variant()!=MapRotation.Variant.BR)throw new IOException("Not a BR trial");
        return session.royaleSpawns(requested);
    }
    @Override public MilitaryMatchController.Frame frame(UUID requested)throws IOException{
        scope(requested);return projection.frame(requested);
    }
    @Override public void equipLife(UUID requested,UUID fighter,MatchLoadouts.Kit kit)throws IOException{
        scope(requested);session.equipLife(requested,fighter,kit);
    }
    @Override public boolean introductionReady(UUID requested)throws IOException{
        scope(requested);
        if(descent==null)return true;
        var active=controller().active().orElseThrow();
        if(active.phase()!=GameCoordinator.Phase.INTRO)throw new IOException("Wrong deployment phase");
        return descent.advance(fighter->{
            if(active.players().contains(fighter)){
                var player=level.getServer().getPlayerList().getPlayer(fighter);
                if(player==null||!requested.equals(session.physicalSession(player)))throw new IOException("Missing deployment human");
                return player;
            }
            var bot=session.bot(requested,fighter).orElseThrow(()->new IOException("Missing deployment bot"));
            if(!(bot instanceof MilitaryBotEntity mob)||mob.militaryActive()||mob.isRemoved()||level.getEntity(fighter)!=mob)
                throw new IOException("Invalid deployment bot");
            return mob;
        });
    }
    @Override public void onStart(UUID requested)throws IOException{scope(requested);session.onStart(requested);}
    @Override public void projectHumanLife(HumanLifeProjection life)throws IOException{
        scope(life.session());projection.projectHumanLife(life);
    }
    public UUID equipmentSession(ServerPlayer player)throws IOException{
        return id==null?null:session.physicalSession(player);
    }
    @Override public boolean running(){
        return id!=null&&level.getServer().isSameThread()&&!controller().faulty()
                &&controller().active().filter(s->id.equals(s.id())&&s.phase()==GameCoordinator.Phase.RUNNING).isPresent();
    }
    /** Both the current model roster and the physical registration must agree. */
    private Optional<LivingEntity> entity(UUID fighter,boolean aliveOnly)throws IOException{
        if(!running()||fighter==null)return Optional.empty();
        var member=controller().physicalRoster(id).stream().filter(m->m.fighter().equals(fighter)
                &&(!aliveOnly||m.captures())).findFirst().orElse(null);
        if(member==null||!(level.getEntity(member.entity()) instanceof LivingEntity e)
                ||e.level()!=level||e.isRemoved()||!e.isAlive()||!level.hasChunkAt(e.blockPosition())
                ||!PhysicalMatchFrame.inside(bounds,new BotBrain.Pos(e.getX(),e.getY(),e.getZ())))
            return Optional.empty();
        if(member.kind()==PhysicalMatchFrame.Kind.PLAYER&&e instanceof ServerPlayer p){
            if(!id.equals(equipmentSession(p))||(aliveOnly&&p.isSpectator()))return Optional.empty();
        }else if(member.kind()==PhysicalMatchFrame.Kind.BOT&&e instanceof MilitaryBotEntity){
            if(session.bot(id,fighter).filter(bot->bot==e).isEmpty())return Optional.empty();
        }else if(member.kind()==PhysicalMatchFrame.Kind.BODY&&MinecraftRoyaleBodies.isBody(e)){
            if(bodies==null||!physicalRoyaleBodyOwner(id,e.getUUID()).filter(fighter::equals).isPresent())return Optional.empty();
        }else return Optional.empty();
        return Optional.of(e);
    }
    @Override public boolean alive(UUID fighter){
        try{return entity(fighter,true).isPresent();}catch(IOException e){return false;}
    }
    /** Capture only the current authenticated online human, before the logout event removes it. */
    public void captureRoyaleDisconnect(ServerPlayer player)throws IOException{
        if(!royale||!running()||reconnect==null||!controller().physicalRoster(id).stream()
                .anyMatch(m->m.fighter().equals(player.getUUID())&&m.kind()==PhysicalMatchFrame.Kind.PLAYER&&m.active()))return;
        if(!id.equals(equipmentSession(player)))throw new IOException("Logout outside authorized BR session");
        reconnect.capture(player);
    }
    @Override public boolean parkRoyaleBody(UUID requested,UUID player,UUID entity,RoyaleMatch.View view)throws IOException{
        scope(requested);if(bodies==null)throw new IOException("BR body unavailable");
        return bodies.parkRoyaleBody(requested,player,entity,view);
    }
    @Override public void projectRoyaleBody(UUID requested,UUID player,UUID entity,RoyaleMatch.View view)throws IOException{
        scope(requested);if(bodies==null)throw new IOException("BR body unavailable");
        bodies.projectRoyaleBody(requested,player,entity,view);
    }
    @Override public boolean resumeRoyaleBody(UUID requested,UUID player,UUID entity,RoyaleMatch.View view)throws IOException{
        scope(requested);return bodies!=null&&bodies.resumeRoyaleBody(requested,player,entity,view);
    }
    @Override public void discardRoyaleBody(UUID requested,UUID player,UUID entity)throws IOException{
        scope(requested);if(bodies==null)throw new IOException("BR body unavailable");
        bodies.discardRoyaleBody(requested,player,entity);
        reconnect.forget(player);
    }
    @Override public Optional<UUID> physicalRoyaleBodyOwner(UUID requested,UUID entity)throws IOException{
        scope(requested);return bodies==null?Optional.empty():projection.physicalRoyaleBodyOwner(requested,entity);
    }
    @Override public boolean targetable(UUID fighter){
        try{return royale?entity(fighter,false).isPresent()&&controller().physicalRoster(id).stream()
            .anyMatch(m->m.fighter().equals(fighter)&&m.active()):alive(fighter);}
        catch(IOException e){return false;}
    }
    @Override public boolean verifyRoyaleRevive(UUID requested,UUID helper,UUID target)throws IOException{
        scope(requested);if(!running()||!royale)return false;
        var a=entity(helper,false).orElse(null);var b=entity(target,false).orElse(null);
        if(a==null||b==null||a.distanceToSqr(b)>9)return false;
        var roster=controller().physicalRoster(requested);
        var av=roster.stream().filter(m->m.fighter().equals(helper)).findFirst().orElse(null);
        var bv=roster.stream().filter(m->m.fighter().equals(target)).findFirst().orElse(null);
        if(av==null||bv==null||bv.life()!=BotBrain.Life.DOWNED)return false;
        return helper.equals(target)?av.life()==BotBrain.Life.DOWNED:av.life()==BotBrain.Life.ALIVE&&a.hasLineOfSight(b);
    }
    @Override public MilitaryCombatEvents.Gun gunForHit(UUID fighter,String gun){
        try {
            var e=entity(fighter,true);if(e.isEmpty()||gun==null)return null;
            var metadata=services.gunForHit(e.get(),gun);
            return metadata!=null&&gun.equals(metadata.id())?metadata:null;
        }catch(IOException ex){return null;}
    }
    private boolean buybackSafe(UUID target,LivingEntity avatar,ArenaDefinition.Block spawn)throws IOException{
        var gas=controller().royaleGas(id).orElse(null);
        double x=spawn.x()+.5,y=spawn.y(),z=spawn.z()+.5;
        if(gas==null||gas.closed()||!gas.current().contains(new GasZone.Position(x,z)))return false;
        var box=avatar.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(x,y,z);
        var pos=new net.minecraft.core.BlockPos(spawn.x(),spawn.y(),spawn.z());
        if(!level.isPositionEntityTicking(pos)||!MinecraftArenaSpawn.safe(level,bounds,avatar,box,x,y,z))return false;
        for(var member:controller().physicalRoster(id)){
            if(!member.active()||member.fighter().equals(target))continue;
            var other=entity(member.fighter(),false).orElse(null);
            if(other==null)continue;
            if(other.getBoundingBox().intersects(box.inflate(1)))return false;
            if(!Objects.equals(royaleTeams.get(target),royaleTeams.get(member.fighter()))&&other.distanceToSqr(x,y,z)<64)return false;
        }
        return true;
    }
    @Override public Optional<ArenaDefinition.Block> royaleBuybackSpawn(UUID requested,UUID actor,UUID target,ArenaDefinition.Block station)throws IOException{
        scope(requested);pendingBuyback=null;
        if(!running()||!royale||target==null||!royaleTeams.containsKey(actor)||!Objects.equals(royaleTeams.get(actor),royaleTeams.get(target))
                ||!royaleReach(requested,actor,station))return Optional.empty();
        var member=controller().physicalRoster(id).stream().filter(m->m.fighter().equals(target)&&!m.active()).findFirst().orElse(null);
        var avatar=entity(target,false).orElse(null);
        if(member==null||avatar==null)return Optional.empty();
        if(avatar instanceof ServerPlayer player){
            if(!player.isSpectator()||!snapshots.read(target).filter(s->id.equals(s.session())).isPresent())return Optional.empty();
            MinecraftInventoryGuard.requireCleanMenu(player);
        }else if(!(avatar instanceof MilitaryBotEntity bot)||bot.militaryActive()||!bot.isInvisible())return Optional.empty();
        var ordered=candidates.values().stream().sorted(Comparator.<ArenaDefinition.Block>comparingDouble(p->Math.hypot(p.x()-station.x(),p.z()-station.z()))
            .thenComparingInt(ArenaDefinition.Block::x).thenComparingInt(ArenaDefinition.Block::z)).toList();
        for(var spawn:ordered)if(buybackSafe(target,avatar,spawn)){
            pendingBuyback=new Buyback(actor,target,spawn);return Optional.of(spawn);
        }
        return Optional.empty();
    }
    @Override public void royaleReturnFighter(UUID requested,UUID target,ArenaDefinition.Block spawn,MatchLoadouts.Kit starter)throws IOException{
        scope(requested);var pending=pendingBuyback;pendingBuyback=null;
        if(!running()||!royale||pending==null||!pending.target().equals(target)||!pending.spawn().equals(spawn)
                ||!starter.equals(MatchLoadouts.starter(catalog)))throw new IOException("Foreign BR buyback");
        var avatar=entity(target,false).orElseThrow(()->new IOException("Missing buyback avatar"));
        var member=controller().physicalRoster(id).stream().filter(m->m.fighter().equals(target)&&m.life()==BotBrain.Life.ALIVE).findFirst().orElseThrow();
        if(!buybackSafe(target,avatar,spawn))throw new IOException("Buyback spawn became unsafe");
        double x=spawn.x()+.5,y=spawn.y(),z=spawn.z()+.5;
        if(avatar instanceof ServerPlayer player){
            if(!player.isSpectator())throw new IOException("Expected eliminated human");
            player.setCamera(player);player.setForcedPose(null);services.suspendCombat(player);
            MinecraftWorldPort.teleport(player,new MinecraftWorldPort.Destination(level,x,y,z,player.getYRot(),player.getXRot()));
            player.setDeltaMovement(0,0,0);player.fallDistance=0;
            session.equipLife(id,target,starter);
            var life=controller().humanLife(id,target,level.dimension().location().toString()).orElseThrow();
            projection.projectHumanLife(life);
        }else{
            if(!session.botBridge(id).placeBot(id,target,new BotBrain.Pos(x,y,z)))throw new IOException("Bot buyback placement refused");
            session.equipLife(id,target,starter);
            session.projectBotLife(id,target,new BotMatchRuntime.LifeProjection(member.life(),member.health(),member.maxHealth(),member.armor()));
        }
    }
    @Override public Optional<ArenaDefinition.Block> royalePlaceDrop(UUID requested,RoyaleMatch.Drop drop)throws IOException{
        scope(requested);if(!running()||loot==null)return Optional.empty();
        var gas=controller().royaleGas(requested);
        return gas.isEmpty()?Optional.empty():loot.place(drop,gas.get());
    }
    @Override public boolean royaleReach(UUID requested,UUID actor,ArenaDefinition.Block location)throws IOException{
        scope(requested);return running()&&loot!=null&&loot.reach(actor,location);
    }
    @Override public boolean royaleCanDeliver(UUID requested,UUID actor,RoyaleInteractions.Reward reward)throws IOException{
        scope(requested);return running()&&loot!=null&&loot.canDeliver(actor,reward);
    }
    @Override public void royaleDeliver(UUID requested,UUID actor,RoyaleInteractions.Reward reward)throws IOException{
        scope(requested);if(!running()||loot==null)throw new IOException("BR delivery unavailable");
        loot.deliver(actor,reward);
    }
    @Override public boolean defending(UUID actor,UUID victim){return false;}
    @Override public void notices(List<MilitaryCombatEvents.Notice> notices){/* controller retains personal HUD notices */}
    @Override public Optional<BotMatchRuntime.Senses> observeBot(UUID requested,UUID fighter,long tick)throws IOException{
        scope(requested);return session.observeBot(requested,fighter,tick);
    }
    @Override public void executeBot(UUID requested,BotScheduler.Plan plan)throws IOException{scope(requested);session.executeBot(requested,plan);}
    @Override public void idleBot(UUID requested,UUID fighter)throws IOException{scope(requested);session.idleBot(requested,fighter);}
    @Override public void projectBotLife(UUID requested,UUID fighter,BotMatchRuntime.LifeProjection life)throws IOException{
        scope(requested);session.projectBotLife(requested,fighter,life);
    }
    @Override public List<SafeSpawnSelector.Candidate> spawnCandidates(UUID requested,UUID fighter)throws IOException{
        scope(requested);if(!running()||royale)return List.of();
        var out=new ArrayList<SafeSpawnSelector.Candidate>();
        for(var e:candidates.entrySet()){
            var c=services.candidate(requested,fighter,e.getKey(),e.getValue());
            if(c==null||!e.getKey().equals(c.id()))throw new IOException("Foreign spawn candidate");
            out.add(merge(c,respawns.candidate(fighter,e.getKey(),e.getValue())));
        }
        return List.copyOf(out);
    }
    private static SafeSpawnSelector.Candidate merge(SafeSpawnSelector.Candidate a,SafeSpawnSelector.Candidate b){
        return new SafeSpawnSelector.Candidate(a.id(),Math.min(a.nearestEnemyDistance(),b.nearestEnemyDistance()),
                a.enemyLineOfSight()||b.enemyLineOfSight(),a.safeGeometry()&&b.safeGeometry(),a.occupied()||b.occupied());
    }
    @Override public boolean allowsExposedRespawn(){return true;}
    @Override public boolean placeRespawn(UUID requested,UUID fighter,String candidate)throws IOException{
        scope(requested);var spawn=candidates.get(candidate);
        if(!running()||royale||spawn==null)return false;
        var c=services.candidate(requested,fighter,candidate,spawn);
        if(c==null||!candidate.equals(c.id()))return false;
        c=merge(c,respawns.candidate(fighter,candidate,spawn));
        if(!c.safeGeometry()||c.occupied()||c.nearestEnemyDistance()<2)return false;
        if(c.enemyLineOfSight()||c.nearestEnemyDistance()<8){
            // Revalidate the fallback against every current candidate, not client coordinates.
            var fresh=spawnCandidates(requested,fighter);
            if(fresh.stream().anyMatch(v->v.safeGeometry()&&!v.occupied()&&!v.enemyLineOfSight()&&v.nearestEnemyDistance()>=8))return false;
        }
        var member=controller().physicalRoster(requested).stream().filter(m->m.fighter().equals(fighter)).findFirst().orElse(null);
        if(member==null||member.active())return false;
        if(member.kind()==PhysicalMatchFrame.Kind.PLAYER)return projection.placeHumanRespawn(requested,fighter,spawn);
        if(member.kind()!=PhysicalMatchFrame.Kind.BOT)return false;
        return session.botBridge(requested).placeBot(requested,fighter,new BotBrain.Pos(spawn.x()+.5,spawn.y(),spawn.z()+.5));
    }
}
