package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import java.io.IOException;
import java.util.*;

/** Candidate central delegate, one instance per mounted match. No independent tick loop or kit grants.
 * The owning port must still supply validated respawn geometry, TaCZ suspension and world lifecycle. */
public final class MinecraftSessionProjection {
    public interface Controls {
        void suspendCombat(ServerPlayer player)throws IOException;
        boolean safeRespawn(UUID session,ServerPlayer player,ArenaDefinition.Block spawn)throws IOException;
    }
    private final UUID session;
    private final ServerLevel level;
    private final ArenaDefinition map;
    private final MilitaryMatchController controller;
    private final BotEntityBridge<PathfinderMob> bots;
    private final MinecraftRoyaleBodyPort bodies;
    private final MinecraftHumanLife humanLife;
    private final int objectives;
    public MinecraftSessionProjection(UUID session,ServerLevel level,ArenaDefinition map,GamesLobby.Plan plan,MilitaryMatchController controller,BotEntityBridge<PathfinderMob> bots,MinecraftRoyaleBodyPort bodies,Controls controls){
        this.session=Objects.requireNonNull(session);this.level=Objects.requireNonNull(level);this.map=Objects.requireNonNull(map);this.controller=Objects.requireNonNull(controller);this.bots=Objects.requireNonNull(bots);Objects.requireNonNull(controls);
        boolean royale=plan.settings().variant()==MapRotation.Variant.BR;
        if(royale!=(bodies!=null)||!map.variants().contains(plan.settings().variant()))throw new IllegalArgumentException("Wrong mounted mode");
        this.bodies=bodies;objectives=PhysicalSessionAuthority.objectives(plan.settings());
        humanLife=new MinecraftHumanLife(level,map,session,controller,new MinecraftHumanLife.Authority(){
            public boolean authorized(UUID s,ServerPlayer p)throws IOException{return authorizeHuman(s,p);}
            public void suspendCombat(ServerPlayer p)throws IOException{controls.suspendCombat(p);}
            public boolean safeRespawn(UUID s,ServerPlayer p,ArenaDefinition.Block spawn)throws IOException{return authorizeHuman(s,p)&&controls.safeRespawn(s,p,spawn);}
        });
    }
    private String dimension(){return level.dimension().location().toString();}
    private void requireThread(){if(!level.getServer().isSameThread())throw new IllegalStateException("Not server thread");}
    private PhysicalSessionAuthority gate(List<PhysicalMatchFrame.Member> roster){return new PhysicalSessionAuthority(session,dimension(),roster);}
    private GameCoordinator.Session active(){return controller.active().orElse(null);}
    private boolean registeredPlayer(ServerPlayer p){return p.serverLevel()==level&&level.getServer().getPlayerList().getPlayer(p.getUUID())==p&&level.getEntity(p.getUUID())==p&&!p.isRemoved();}
    private boolean authorized(PhysicalSessionAuthority gate,UUID s,PhysicalMatchFrame.Member m,LivingEntity entity)throws IOException{
        if(entity.level()!=level||level.getEntity(entity.getUUID())!=entity||entity.isRemoved())return false;
        UUID proof=null;PhysicalMatchFrame.Kind kind;
        if(entity instanceof ServerPlayer p){kind=PhysicalMatchFrame.Kind.PLAYER;if(registeredPlayer(p))proof=p.getUUID();}
        else if(MinecraftRoyaleBodies.isBody(entity)){kind=PhysicalMatchFrame.Kind.BODY;proof=physicalRoyaleBodyOwner(s,entity.getUUID()).orElse(null);}
        else if(entity instanceof MilitaryBotEntity){kind=PhysicalMatchFrame.Kind.BOT;if(bots.entity(s,entity.getUUID()).filter(e->e==entity).isPresent())proof=entity.getUUID();}
        else return false;
        return gate.authorized(active(),s,dimension(),m,entity.getUUID(),kind,proof);
    }
    private boolean authorizeHuman(UUID s,ServerPlayer p)throws IOException{
        requireThread();var gate=gate(controller.physicalRoster(session));
        return gate.member(p.getUUID()).filter(m->m.kind()==PhysicalMatchFrame.Kind.PLAYER).isPresent()&&authorized(gate,s,gate.member(p.getUUID()).orElseThrow(),p);
    }
    /** Proof for the equipment gate; never infer a session merely from its dimension. */
    public UUID equipmentSession(ServerPlayer p)throws IOException{
        requireThread();if(!registeredPlayer(p)||!map.bounds().contains(new ArenaDefinition.Block(p.blockPosition().getX(),p.blockPosition().getY(),p.blockPosition().getZ())))return null;
        return authorizeHuman(session,p)?session:null;
    }
    /** Delegate MilitaryMatchController.Port.frame here, after the model enters RUNNING. */
    public MilitaryMatchController.Frame frame(UUID s)throws IOException{
        requireThread();var roster=controller.physicalRoster(session);var gate=gate(roster);
        if(!gate.owns(active(),s,dimension()))throw new IOException("Foreign or inactive frame");
        return new MinecraftMatchFrame(level,map,session,new MinecraftMatchFrame.Authority(){
            public boolean authorized(UUID id,PhysicalMatchFrame.Member member,LivingEntity entity)throws IOException{return MinecraftSessionProjection.this.authorized(gate,id,member,entity);}
            public void humanLife(ServerPlayer player,PhysicalMatchFrame.Member member)throws IOException{throw new IOException("Use controller projectHumanLife; no duplicate projection");}
        }).frame(roster,objectives);
    }
    /** Sensing delegate for the native bot Binding. Team relation and available sites must
     * come from the trusted current match, never a packet. Bodies are omitted until the
     * physical target router can translate fighter identity into a disconnected body. */
    public Optional<BotMatchRuntime.Senses> botSenses(UUID s,PathfinderMob actor,long tick,
            java.util.function.BiPredicate<UUID,UUID> hostile,List<BotBrain.Site> sites,boolean recentlyHit)throws IOException{
        requireThread();Objects.requireNonNull(hostile);Objects.requireNonNull(sites);
        var roster=controller.physicalRoster(session);var gate=gate(roster);
        var self=gate.member(actor.getUUID()).orElse(null);
        if(tick<0||self==null||self.kind()!=PhysicalMatchFrame.Kind.BOT||!self.active()||!authorized(gate,s,self,actor))return Optional.empty();
        var position=position(actor);if(!PhysicalMatchFrame.inside(map.bounds(),position))return Optional.empty();
        var enemies=new ArrayList<BotBrain.Enemy>();var allies=new ArrayList<BotBrain.Ally>();
        for(var member:roster){
            if(!member.active()||member.kind()==PhysicalMatchFrame.Kind.BODY||member.entity().equals(actor.getUUID()))continue;
            if(!(level.getEntity(member.entity()) instanceof LivingEntity target)||!target.isAlive()||!authorized(gate,s,member,target))continue;
            if(target instanceof ServerPlayer p&&(p.isSpectator()||p.isCreative()))continue;
            var pos=position(target);if(!PhysicalMatchFrame.inside(map.bounds(),pos)||position.distance(pos)>90||!actor.hasLineOfSight(target))continue;
            var from=new BotBrain.Pos(actor.getX(),actor.getEyeY(),actor.getZ());var to=new BotBrain.Pos(target.getX(),target.getEyeY(),target.getZ());
            if(controller.smokeObscures(session,from,to))continue;
            if(hostile.test(self.fighter(),member.fighter()))enemies.add(new BotBrain.Enemy(member.fighter(),pos,true));
            else allies.add(new BotBrain.Ally(member.fighter(),pos,member.life()==BotBrain.Life.DOWNED));
        }
        var safeSites=sites.stream().filter(site->site.available()&&PhysicalMatchFrame.inside(map.bounds(),site.pos())).toList();
        // MinecraftBotWorld replaces the placeholder ammunition with live TaCZ state.
        return Optional.of(new BotMatchRuntime.Senses(position,0,0,false,recentlyHit,enemies,allies,safeSites));
    }
    private static BotBrain.Pos position(LivingEntity e){return new BotBrain.Pos(e.getX(),e.getY(),e.getZ());}
    public void projectHumanLife(HumanLifeProjection life)throws IOException{requireThread();humanLife.project(life);}
    /** The owner resolves the server-selected manifest candidate before calling this method. */
    public boolean placeHumanRespawn(UUID s,UUID fighter,ArenaDefinition.Block spawn)throws IOException{
        requireThread();if(!session.equals(s))return false;var p=level.getServer().getPlayerList().getPlayer(fighter);return p!=null&&humanLife.placeRespawn(p,spawn);
    }
    /** Independent physical proof plus current model lease; tags alone never authorize damage. */
    public Optional<UUID> physicalRoyaleBodyOwner(UUID s,UUID entity){
        requireThread();if(bodies==null||!session.equals(s))return Optional.empty();
        var model=controller.royaleBodyOwner(s,entity);return model.isPresent()&&model.equals(bodies.physicalRoyaleBodyOwner(s,entity))?model:Optional.empty();
    }
}
