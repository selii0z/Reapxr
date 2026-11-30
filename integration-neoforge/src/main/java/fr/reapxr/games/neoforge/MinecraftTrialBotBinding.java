package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.io.IOException;
import java.util.*;

/** Trial arena perception from the registered physical roster, never a global entity scan.
 * The external binding supplies only the registered entity factory and admission veto.
 * Navigation and firing are independently rechecked by MinecraftBotWorld. */
final class MinecraftTrialBotBinding implements MinecraftBotWorld.Binding {
    private final ServerLevel level;
    private final UUID session;
    private final ArenaDefinition map;
    private final MilitaryMatchController controller;
    private final MinecraftTrialRespawns.Entities entities;
    private final MinecraftBotWorld.Binding factory;
    private record Member(boolean bot,int team,ArenaMatch.Side side){}
    private final Map<UUID,Member> roster;
    MinecraftTrialBotBinding(ServerLevel level,UUID session,ArenaDefinition map,GamesLobby.Plan plan,
            MilitaryMatchController controller,MinecraftTrialRespawns.Entities entities,MinecraftBotWorld.Binding factory){
        this.level=Objects.requireNonNull(level);this.session=Objects.requireNonNull(session);
        this.map=Objects.requireNonNull(map);this.controller=Objects.requireNonNull(controller);
        this.entities=Objects.requireNonNull(entities);this.factory=Objects.requireNonNull(factory);
        var members=new HashMap<UUID,Member>();
        for(var f:plan.arena())if(members.putIfAbsent(f.id(),new Member(f.bot(),f.side()==null?-1:f.side().ordinal(),f.side()))!=null)
            throw new IllegalArgumentException("Duplicate fighter");
        for(var f:plan.royale())if(members.putIfAbsent(f.id(),new Member(f.bot(),f.team(),null))!=null)
            throw new IllegalArgumentException("Duplicate fighter");
        roster=Map.copyOf(members);
    }
    private boolean phase(GameCoordinator.Phase phase){
        return level.getServer().isSameThread()&&!controller.faulty()
            &&controller.active().filter(s->session.equals(s.id())&&s.phase()==phase).isPresent();
    }
    @Override public MilitaryBotEntity newBot(ServerLevel target)throws IOException{
        if(target!=level||!phase(GameCoordinator.Phase.PREPARING))throw new IOException("Foreign trial bot factory");
        return factory.newBot(target);
    }
    @Override public boolean authorized(UUID id,UUID fighter){
        var m=roster.get(fighter);
        return session.equals(id)&&phase(GameCoordinator.Phase.PREPARING)&&m!=null&&m.bot()
            &&factory.authorized(id,fighter);
    }
    private boolean alive(UUID fighter){
        try{return phase(GameCoordinator.Phase.RUNNING)&&entities.entity(fighter,true).isPresent();}
        catch(IOException ex){return false;}
    }
    @Override public boolean canFight(UUID fighter){var m=roster.get(fighter);return m!=null&&m.bot()&&alive(fighter);}
    private boolean opponents(UUID a,UUID b){
        var x=roster.get(a);var y=roster.get(b);
        return x!=null&&y!=null&&!a.equals(b)&&(x.team()<0||x.team()!=y.team());
    }
    @Override public boolean enemy(UUID actor,UUID target){
        if(!canFight(actor)||!opponents(actor,target))return false;
        try{return entities.entity(target,false).isPresent()&&controller.physicalRoster(session).stream()
            .anyMatch(m->m.fighter().equals(target)&&m.active());}catch(IOException e){return false;}
    }
    @Override public boolean smokeObscures(BotBrain.Pos from,BotBrain.Pos to){
        return !phase(GameCoordinator.Phase.RUNNING)||controller.smokeObscures(session,from,to);
    }
    private static BotBrain.Pos pos(LivingEntity e){return new BotBrain.Pos(e.getX(),e.getY(),e.getZ());}
    private static BotBrain.Pos eye(LivingEntity e){return new BotBrain.Pos(e.getX(),e.getEyeY(),e.getZ());}
    @Override public Optional<BotMatchRuntime.Senses> senses(PathfinderMob actor,long tick)throws IOException{
        if(tick<0||!canFight(actor.getUUID())||entities.entity(actor.getUUID(),true).orElse(null)!=actor)
            return Optional.empty();
        var enemies=new ArrayList<BotBrain.Enemy>();var allies=new ArrayList<BotBrain.Ally>();
        var here=pos(actor);
        var physical=new HashMap<UUID,PhysicalMatchFrame.Member>();
        for(var member:controller.physicalRoster(session))if(member.active())physical.put(member.fighter(),member);
        for(UUID id:roster.keySet().stream().sorted().toList()){
            if(id.equals(actor.getUUID()))continue;
            var target=entities.entity(id,false).orElse(null);
            var life=physical.get(id);
            if(life==null)continue;
            if(target==null||target.isInvisible()||actor.distanceToSqr(target)>90*90
                    ||!actor.hasLineOfSight(target)||smokeObscures(eye(actor),eye(target)))continue;
            if(opponents(actor.getUUID(),id))enemies.add(new BotBrain.Enemy(id,pos(target),true));
            else allies.add(new BotBrain.Ally(id,pos(target),life.life()==BotBrain.Life.DOWNED));
        }
        // Rotate a bounded patrol shortlist. Exclude the current position so that a bot
        // does not endlessly select the same nearest waypoint.
        var sites=new ArrayList<BotBrain.Site>();
        var member=roster.get(actor.getUUID());
        if(member.side()!=null){
            for(var site:DominationBotSites.forTeam(map,member.side(),controller.dominationObjectives(session))){
                var zone=map.objectives().get(site.id().substring("objective_".length()));
                if(zone==null)continue;
                // Keep one destination per objective, but distribute teammates around
                // its interior. Prefer a nearby safe position already reached.
                var slots=new ArrayList<>(DominationBotSites.standingSlots(zone,actor.getUUID()));
                slots.sort(Comparator.comparingInt(dest->here.distance(dest)<=1.5?0:1));
                for(var dest:slots){
                    var box=actor.getDimensions(Pose.STANDING).makeBoundingBox(dest.x(),dest.y(),dest.z());
                    if(!MinecraftArenaSpawn.safe(level,map.bounds(),actor,box,dest.x(),dest.y(),dest.z()))continue;
                    sites.add(new BotBrain.Site(site.id(),site.kind(),dest,true));break;
                }
            }
        }
        var gas=controller.royaleGas(session);
        if(gas.isPresent()){
            var circle=gas.get().current();
            var center=circle.center();
            // The test map is flat; use its authored floor level and real collision checks.
            var dest=new BotBrain.Pos(Math.floor(center.x())+.5,map.bounds().min().y()+1,Math.floor(center.z())+.5);
            if(circle.contains(new GasZone.Position(dest.x(),dest.z()))&&MinecraftArenaSpawn.safe(level,map.bounds(),actor,
                    actor.getDimensions(Pose.STANDING).makeBoundingBox(dest.x(),dest.y(),dest.z()),dest.x(),dest.y(),dest.z()))
                sites.add(new BotBrain.Site("gas_center",BotBrain.SiteKind.GAS_SAFE,dest,true));
            for(var p:map.spawns().stream().filter(p->circle.contains(new GasZone.Position(p.x()+.5,p.z()+.5)))
                    .sorted(Comparator.comparingDouble(p->here.horizontal(new BotBrain.Pos(p.x()+.5,p.y(),p.z()+.5)))).limit(8).toList()){
                var safe=new BotBrain.Pos(p.x()+.5,p.y(),p.z()+.5);
                if(MinecraftArenaSpawn.safe(level,map.bounds(),actor,actor.getDimensions(Pose.STANDING).makeBoundingBox(safe.x(),safe.y(),safe.z()),safe.x(),safe.y(),safe.z()))
                    sites.add(new BotBrain.Site("gas_"+p.x()+"_"+p.z(),BotBrain.SiteKind.GAS_SAFE,safe,true));
            }
        }
        var starts=map.spawns();
        int offset=Math.floorMod(actor.getUUID().hashCode()+(int)(tick/200),starts.size());
        var order=new ArrayList<Integer>();
        for(int i=0;i<starts.size();i++)order.add((offset+i)%starts.size());
        boolean deathmatch=map.variants().contains(MapRotation.Variant.INDIVIDUAL);
        if(deathmatch){
            // Local connected lanes offer short patrol hops rather than a random
            // strip on the opposite side of the arena. Stable sort preserves
            // the actor-specific tie order; the brain retains its chosen site.
            order.sort(Comparator.comparingDouble(i->{
                var p=starts.get(i);
                return here.horizontal(new BotBrain.Pos(p.x()+.5,p.y(),p.z()+.5));
            }));
        }
        int limit=deathmatch?12:6;
        for(int index:order){
            if(sites.size()>=limit)break;
            var p=starts.get(index);
            var dest=new BotBrain.Pos(p.x()+.5,p.y(),p.z()+.5);
            if(here.distance(dest)<(deathmatch?2:5))continue;
            var box=actor.getDimensions(Pose.STANDING).makeBoundingBox(dest.x(),dest.y(),dest.z());
            if(!MinecraftArenaSpawn.safe(level,map.bounds(),actor,box,dest.x(),dest.y(),dest.z()))continue;
            sites.add(new BotBrain.Site("patrol_"+index,BotBrain.SiteKind.PATROL,dest,true));
        }
        // In the training arena, offer a small set of real opaque cover positions
        // only for a wounded actor. Never query the position of a hidden opponent.
        var own=physical.get(actor.getUUID());
        if(deathmatch&&own!=null&&own.health()*100L<own.maxHealth()*35L&&!enemies.isEmpty()){
            var nearest=enemies.stream().min(Comparator.comparingDouble(e->here.distance(e.pos()))).orElseThrow();
            var target=entities.entity(nearest.id(),false).orElse(null);
            if(target!=null){
                int cx=actor.blockPosition().getX(),cz=actor.blockPosition().getZ(),y=map.bounds().min().y()+1;
                var candidates=new ArrayList<BotBrain.Pos>();
                for(int dx=-8;dx<=8;dx+=2)for(int dz=-8;dz<=8;dz+=2){
                    double x=cx+dx+.5,z=cz+dz+.5;
                    var dest=new BotBrain.Pos(x,y,z);
                    if(here.distance(dest)>2&&here.distance(dest)<=10)candidates.add(dest);
                }
                candidates.sort(Comparator.comparingDouble(here::distance));
                int accepted=0,checked=0;
                for(var dest:candidates){
                    if(checked++>=48||accepted>=3)break;
                    var box=actor.getDimensions(Pose.STANDING).makeBoundingBox(dest.x(),dest.y(),dest.z());
                    if(!MinecraftArenaSpawn.safe(level,map.bounds(),actor,box,dest.x(),dest.y(),dest.z()))continue;
                    var end=new Vec3(dest.x(),dest.y()+actor.getEyeHeight(),dest.z());
                    if(level.clip(new ClipContext(target.getEyePosition(),end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,actor)).getType()!=HitResult.Type.BLOCK)continue;
                    sites.add(new BotBrain.Site("cover_"+(int)Math.floor(dest.x())+"_"+(int)Math.floor(dest.z()),BotBrain.SiteKind.COVER,dest,true));
                    accepted++;
                }
            }
        }
        // Actual ammunition and busy state are filled by MinecraftBotWorld.observe.
        return Optional.of(new BotMatchRuntime.Senses(here,0,0,controller.royaleBusy(session,actor.getUUID()),false,enemies,allies,sites));
    }
    @Override public boolean interact(PathfinderMob actor,String site){return false;} // deathmatch has no physical shop
}
