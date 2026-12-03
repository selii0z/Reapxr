package fr.reapxr.games.neoforge;

import fr.reapxr.games.zombies.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import java.util.*;
import java.util.function.BiPredicate;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import static fr.reapxr.games.zombies.ZombieSpawnBridge.Identity;
import static fr.reapxr.games.zombies.ZombieCombat.Position;

/** One native combat adapter per arena. Activate only after the central damage, arena,
 * and mutation guards are installed and the event binding is attached. */
public final class ZombieMinecraftCombat implements ZombieCombat.Port {
    public interface Authority {
        boolean fighter(ServerPlayer player,UUID session);
        /** Runtime must deliver scoped damage through the same fatal-hit path as ordinary attacks. */
        void blast(ServerPlayer player,UUID session,Position origin,float damage);
    }
    private final ServerLevel level;
    private final UUID session;
    private final ZombieMinecraftSpawns spawns;
    private final Authority authority;
    private boolean enabled;
    private Events events;

    @FunctionalInterface
    public interface DeathHandler {
        boolean death(Identity identity, UUID killer, Position origin);
    }

    /** Keep the binding attached until the arena has removed its owned entities. */
    public Events attach(IEventBus bus, BiPredicate<Identity, UUID> mayTarget, DeathHandler death) {
        if (!level.getServer().isSameThread() || events != null) throw new IllegalStateException("Combat binding");
        var binding = new Events(bus, mayTarget, death);
        bus.register(binding);
        events = binding;
        return binding;
    }

    public final class Events implements AutoCloseable {
        private final IEventBus bus;
        private final BiPredicate<Identity, UUID> mayTarget;
        private final DeathHandler death;

        private Events(IEventBus bus, BiPredicate<Identity, UUID> mayTarget, DeathHandler death) {
            this.bus = Objects.requireNonNull(bus);
            this.mayTarget = Objects.requireNonNull(mayTarget);
            this.death = Objects.requireNonNull(death);
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void onTarget(LivingChangeTargetEvent event) {
            guardTarget(event, mayTarget);
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void onDeath(LivingDeathEvent event) {
            finishDeath(event, death);
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void onDrops(LivingDropsEvent event) {
            drops(event);
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void onExperience(LivingExperienceDropEvent event) {
            experience(event);
        }

        @Override
        public void close() {
            if (!level.getServer().isSameThread()) throw new IllegalStateException("server thread");
            if (events != this) return;
            disable();
            bus.unregister(this);
            events = null;
        }
    }
    public ZombieMinecraftCombat(ServerLevel level,UUID session,ZombieMinecraftSpawns spawns,Authority authority){
        this.level=Objects.requireNonNull(level);this.session=Objects.requireNonNull(session);this.spawns=Objects.requireNonNull(spawns);this.authority=Objects.requireNonNull(authority);
    }
    /** Must be called only after the runtime has installed its target and damage guards. */
    public void enable(){if(!level.getServer().isSameThread()||events==null)throw new IllegalStateException("Combat events not attached");enabled=true;}
    public void disable(){enabled=false;}
    private ServerPlayer fighter(UUID id){
        if(!enabled||id==null||!level.getServer().isSameThread())return null;
        var p=level.getServer().getPlayerList().getPlayer(id);
        return p!=null&&p.serverLevel()==level&&p.isAlive()&&!p.isSpectator()&&!p.isCreative()&&authority.fighter(p,session)?p:null;
    }
    private static Optional<Position> position(LivingEntity e){
        if(e==null)return Optional.empty();try{return Optional.of(new Position(e.getX(),e.getY(),e.getZ()));}catch(IllegalArgumentException ex){return Optional.empty();}
    }
    private Optional<Zombie> entity(Identity id){return spawns.zombie(id.session(),id.entity(),id.token()).filter(Zombie.class::isInstance).map(Zombie.class::cast);}
    @Override public Optional<Position> player(UUID id){return position(fighter(id));}
    @Override public Optional<Position> zombie(Identity id){return enabled?entity(id).flatMap(ZombieMinecraftCombat::position):Optional.empty();}
    @Override public void target(Identity id,Optional<UUID> target){
        entity(id).ifPresent(z->{var p=target.map(this::fighter).orElse(null);
            if(p==null){z.setTarget(null);z.getNavigation().stop();z.setNoAi(true);return;}
            z.setNoAi(false);if(z.getTarget()!=p)z.setTarget(p);
        });
    }
    /** Vanilla target goals may propose a target; never allow them to override the arena boundary. */
    private void guardTarget(LivingChangeTargetEvent event,BiPredicate<Identity,UUID> mayTarget){
        spawns.identify(event.getEntity()).ifPresent(id->{var target=event.getNewAboutToBeSetTarget();
            if(target!=null&&(!enabled||!(target instanceof ServerPlayer p)||!mayTarget.test(id,p.getUUID())))event.setCanceled(true);
        });
    }
    /** Central damage hook must use this alongside its normal restrictions; this is not a global bypass. */
    public boolean mayAttack(LivingEntity attacker,ServerPlayer target,ZombieCombat combat){
        return enabled&&spawns.identify(attacker).filter(id->combat.mayTarget(id,target.getUUID())).isPresent();
    }
    private boolean finishDeath(LivingDeathEvent event,DeathHandler death){
        if(!enabled||event.isCanceled())return false;
        var entity=event.getEntity();var id=spawns.identify(entity).orElse(null);if(id==null)return false;
        var pos=position(entity);UUID killer=event.getSource().getEntity() instanceof ServerPlayer p&&fighter(p.getUUID())==p?p.getUUID():null;
        return death.death(id,killer,pos.orElse(null));
    }
    /** Suppress vanilla rewards even after the core has removed the active wave token. */
    private void drops(LivingDropsEvent event){if(spawns.identify(event.getEntity()).isPresent())event.setCanceled(true);}
    private void experience(LivingExperienceDropEvent event){if(spawns.identify(event.getEntity()).isPresent())event.setDroppedExperience(0);}
    @Override public void visual(Position p){if(enabled)level.sendParticles(ParticleTypes.EXPLOSION,p.x(),p.y()+1,p.z(),1,0,0,0,0);}
    @Override public void blast(UUID id,Position origin,float damage){var p=fighter(id);if(p!=null&&damage==ZombieCombat.BLAST_DAMAGE&&position(p).filter(v->ZombieCombat.blastRange(origin,v)).isPresent())authority.blast(p,session,origin,damage);}
    /** Physical power pickups share the existing server-owned fighter and spawn registry. */
    @Override public Optional<ZombiePowerEffects.Port> powerPort(){
        if(!enabled||!level.getServer().isSameThread())return Optional.empty();
        return Optional.of(new ZombieNativePowerEffects(session,level,new ZombieNativePowerEffects.Registry(){
            public Optional<ServerPlayer> fighter(UUID id,UUID player){
                return session.equals(id)?Optional.ofNullable(ZombieMinecraftCombat.this.fighter(player)):Optional.empty();
            }
            public Optional<LivingEntity> zombie(UUID id,UUID entity,long token){
                return session.equals(id)?spawns.zombie(id,entity,token):Optional.empty();
            }
        }));
    }
    @Override public boolean powerVisible(UUID id,Position origin){
        var p=fighter(id);if(p==null)return false;
        var target=new net.minecraft.world.phys.Vec3(origin.x(),origin.y()+.5,origin.z());
        var context=new net.minecraft.world.level.ClipContext(p.getEyePosition(),target,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,p);
        return level.clip(context).getType()==net.minecraft.world.phys.HitResult.Type.MISS;
    }
    /** Transient particles only: no ItemEntity, collectible item or persistent state in the world. */
    @Override public void powerVisual(ZombieRules.Power power,Position origin){
        if(!enabled||!level.getServer().isSameThread())return;
        var particle=switch(power){
            case DOUBLE -> ParticleTypes.HAPPY_VILLAGER;
            case INSTA -> ParticleTypes.CRIT;
            case AMMO -> ParticleTypes.ENCHANT;
            case NUKE -> ParticleTypes.FLAME;
        };
        level.sendParticles(particle,origin.x(),origin.y()+.5,origin.z(),6,.2,.3,.2,0);
    }
}
