package fr.reapxr.games.neoforge;

import fr.reapxr.games.zombies.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.damagesource.DamageSource;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.entity.EntityKineticBullet;
import java.util.Objects;
import static fr.reapxr.games.zombies.ZombieDamageRouter.Route;

/** Inject the same instance into both native damage guards and register
 * finalDamage exactly once. Keep installed during cleanup; do not activate without a complete Host. */
public final class ZombieMinecraftDamage {
    private final ZombieServerRuntime runtime;
    private final ZombieNativeAuthority authority;
    private final ZombieDamageRouter router;
    private final ZombieMinecraftLife life;
    public ZombieMinecraftDamage(ZombieServerRuntime runtime,ZombieNativeAuthority authority,ZombieMinecraftLife life){
        this.runtime=Objects.requireNonNull(runtime);this.authority=Objects.requireNonNull(authority);this.router=authority.router(runtime);this.life=Objects.requireNonNull(life);
    }
    public void register(IEventBus bus){bus.register(this);}
    private boolean scoped(Entity e){return e!=null&&(e instanceof ServerPlayer p&&authority.member(p.getUUID())||e.getTags().contains("reapxr.zombie"));}
    private ZombieArenaAccess.Player p(Entity e){return e instanceof ServerPlayer p?authority.player(p):null;}
    private ZombieArenaAccess.Zombie z(Entity e){return e instanceof LivingEntity l?authority.zombie(l):null;}
    private boolean source(Entity a,Entity direct){return a!=null&&direct!=null&&a.level()==direct.level()&&(a==direct||direct instanceof Projectile projectile&&projectile.getOwner()==a);}
    public Route route(DamageSource src,LivingEntity target){
        if(!authority.applies(target))return Route.OTHER;
        var a=src.getEntity();var direct=src.getDirectEntity();boolean managed=scoped(a)||scoped(direct)||scoped(target);
        if(!managed)return Route.OTHER;
        try{return router.route(true,p(a),z(a),p(target),z(target),source(a,direct)&&a.level()==target.level());}catch(RuntimeException ex){return Route.DENY;}
    }
    /** True when the common arena guard should apply the Zombies decision. */
    public boolean guardIncoming(LivingIncomingDamageEvent event) {
        if (event.isCanceled()) return true;
        var decision = route(event.getSource(), event.getEntity());
        if (decision == Route.DENY) event.setCanceled(true);
        return decision != Route.OTHER;
    }
    /** True if this event is owned by Zombies (including denied attempts). */
    public boolean gun(EntityHurtByGunEvent.Pre event){
        var a=event.getAttacker();var t=event.getHurtEntity();var b=event.getBullet();
        Entity endpoint = t != null ? t : a != null ? a : b;
        if(endpoint==null||!authority.applies(endpoint)||!scoped(a)&&!scoped(t)&&!scoped(b))return false;
        try{
            if (!(b instanceof EntityKineticBullet bullet) || event.getGunId() == null || t == null
                    || !event.getGunId().equals(bullet.getGunId()) || !source(a, bullet)
                    || a.level() != t.level()) {
                event.setCanceled(true);
                return true;
            }
            var amount=router.gun(p(a),z(t),event.getGunId().toString(),event.getBaseAmount());
            if(amount.isEmpty())event.setCanceled(true);else event.setBaseAmount((float)amount.getAsDouble());
        }catch(RuntimeException ex){event.setCanceled(true);}
        return true;
    }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void finalDamage(LivingDamageEvent.Pre event){
        if(!(event.getEntity() instanceof ServerPlayer victim)||!authority.applies(victim)||!scoped(victim))return;
        float amount=event.getNewDamage();event.setNewDamage(0); // fail closed before any domain mutation
        try{
            if(route(event.getSource(),victim)!=Route.ZOMBIE_TO_PLAYER)return;
            var result=router.incoming(z(event.getSource().getEntity()),p(victim),victim.getHealth(),victim.getAbsorptionAmount(),amount);
            if(result.fatal()!=ZombieRun.FatalResult.DENIED){victim.setAbsorptionAmount(0);life.fatal(victim,result.fatal());}
            else event.setNewDamage((float)result.amount());
        }catch(RuntimeException ex){runtime.session(victim.getUUID()).ifPresent(s->s.requestRecovery(ex));}
    }
    /** Only the authenticated ZombieCombat.Port callback may invoke this; no synthetic world explosion. */
    public void blast(ServerPlayer victim,ZombieCombat.Position origin){
        try{var result=router.blast(p(victim),origin,victim.getHealth(),victim.getAbsorptionAmount());
            if(result.fatal()!=ZombieRun.FatalResult.DENIED){victim.setAbsorptionAmount(0);life.fatal(victim,result.fatal());}
            else if(result.amount()>0){float absorbed=Math.min(victim.getAbsorptionAmount(),(float)result.amount());victim.setAbsorptionAmount(victim.getAbsorptionAmount()-absorbed);victim.setHealth((float)(victim.getHealth()-result.amount()+absorbed));}
        }catch(RuntimeException ex){runtime.session(victim.getUUID()).ifPresent(s->s.requestRecovery(ex));}
    }
    /** Call from a server-validated interaction, no arbitrary target from packets. */
    public boolean revive(ServerPlayer helper,ServerPlayer target){
        if(helper==null||target==null||!helper.hasLineOfSight(target))return false;
        try{return router.revive(p(helper),p(target));}catch(RuntimeException ex){runtime.session(helper.getUUID()).ifPresent(s->s.requestRecovery(ex));return false;}
    }
}
