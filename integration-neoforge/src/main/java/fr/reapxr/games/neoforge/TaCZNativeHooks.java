package fr.reapxr.games.neoforge;

import com.tacz.guns.api.event.common.GunFirePostEvent;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.entity.EntityKineticBullet;
import fr.reapxr.games.core.MilitaryMatchController;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.LogicalSide;
import java.time.LocalDate;
import java.util.UUID;
import java.util.Objects;
import java.util.function.Function;

/** Native combat hook for the TaCZ 1.2.0 API.
 * Register only when TaCZ is present and the native world adapter is ready.
 * Binding must remain installed through cleanup until all participants have left the arena. */
public final class TaCZNativeHooks {
    public interface Binding {
        MilitaryMatchController controller();
        long serverTick();
        LocalDate serverDate();
        int militaryDamage(float nativeDamage);
        void projectHealth(UUID victim);
        /** Freeze the match and enter recovery; do not retry an already applied hit. */
        void fail(Exception failure);
    }
    private final Function<MinecraftServer, Binding> bindings;
    private final Function<MinecraftServer,ZombieMinecraftDamage> zombies;
    public TaCZNativeHooks(Function<MinecraftServer, Binding> bindings){this(bindings,s->null);}
    public TaCZNativeHooks(Function<MinecraftServer, Binding> bindings,Function<MinecraftServer,ZombieMinecraftDamage> zombies){this.bindings=Objects.requireNonNull(bindings);this.zombies=Objects.requireNonNull(zombies);}
    public void register(IEventBus bus){bus.register(this);}
    private Binding lookup(Entity e){if(e==null||e.getServer()==null)return null;return bindings.apply(e.getServer());}
    private static UUID uuid(Entity e){return e==null?null:e.getUUID();}
    private static String world(Entity e){return e==null?null:e.level().dimension().location().toString();}
    @SubscribeEvent
    public void onFire(GunFirePostEvent event){
        if(event.getLogicalSide()!=LogicalSide.SERVER)return;
        var shooter=event.getShooter();var binding=lookup(shooter);if(binding==null)return;
        try{
            var stack=event.getGunItemStack();var gun=IGun.getIGunOrNull(stack);
            if(gun!=null&&!MinecraftRoyaleBodies.isBody(shooter))binding.controller().shot(uuid(shooter),world(shooter),gun.getGunId(stack).toString());
        }catch(Exception e){binding.fail(e);}
    }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onHit(EntityHurtByGunEvent.Pre event){
        if(event.getLogicalSide()!=LogicalSide.SERVER||event.isCanceled())return;
        var context=event.getHurtEntity()!=null?event.getHurtEntity():event.getAttacker();
        try{if(context!=null&&context.getServer()!=null){var z=zombies.apply(context.getServer());if(z!=null&&z.gun(event))return;}}catch(RuntimeException ex){event.setCanceled(true);return;}
        var victim=event.getHurtEntity();var attacker=event.getAttacker();var binding=lookup(victim);if(binding==null)binding=lookup(attacker);if(binding==null)return;
        var controller=binding.controller();
        if(!MinecraftRoyaleBodies.isBody(attacker)&&!MinecraftRoyaleBodies.isBody(victim)&&!controller.scoped(uuid(attacker),world(attacker))&&!controller.scoped(uuid(victim),world(victim)))return;
        // Never allow native damage as a fallback after the domain model took ownership.
        event.setCanceled(true);
        try{
            if(!(event.getBullet() instanceof EntityKineticBullet projectile)||attacker==null||victim==null
                    ||event.getGunId()==null||MinecraftRoyaleBodies.isBody(attacker)
                    ||!event.getGunId().equals(projectile.getGunId())||projectile.getOwner()!=attacker
                    ||projectile.level()!=attacker.level()||attacker.level()!=victim.level())return;
            float nativeDamage=event.getAmount();
            if(!Float.isFinite(nativeDamage)||nativeDamage<=0)return;
            int damage=binding.militaryDamage(nativeDamage);
            if(damage<=0)return;
            boolean body=MinecraftRoyaleBodies.isBody(victim);
            int dealt=controller.hitPhysical(uuid(projectile),uuid(attacker),world(attacker),uuid(victim),world(victim),body,event.getGunId().toString(),damage,event.isHeadShot(),binding.serverTick());
            if(dealt>0&&!body)binding.projectHealth(uuid(victim)); // body already projected by controller
        }catch(Exception e){binding.fail(e);}
    }
}
