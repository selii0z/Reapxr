package fr.reapxr.games.neoforge;

import fr.reapxr.games.zombies.*;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.fml.LogicalSide;
import java.util.UUID;

/** Native candidate; not registered or compiled. Only the authenticated Zombies runtime may call these methods. */
public final class ZombieMinecraftEffects {
    private static final ResourceLocation SPEED=ResourceLocation.fromNamespaceAndPath("reapxr","zombie_endurance");
    private final ZombieEffects effects;
    private final UUID session;
    public ZombieMinecraftEffects(ZombieEffects effects,UUID session){this.effects=effects;this.session=session;}
    private static String world(ServerPlayer p){return p.level().dimension().location().toString();}
    private static boolean live(ServerPlayer p){return p.getServer()!=null&&p.getServer().isSameThread()&&p.getServer().getPlayerList().getPlayer(p.getUUID())==p&&p.isAlive();}
    /** Called after machine authorization, inside the commerce transaction. */
    public boolean pack(ServerPlayer p,float multiplier){
        if(!live(p))return false;
        var stack=p.getMainHandItem();var gun=IGun.getIGunOrNull(stack);if(gun==null)return false;
        var id=gun.getGunId(stack);return id!=null&&effects.pack(session,world(p),p.getUUID(),id.toString(),TimelessAPI.getCommonGunIndex(id).isPresent(),multiplier);
    }
    /** Called once for a validated TaCZ event, using the target token from the server's entity registry. */
    public void gunHit(EntityHurtByGunEvent.Pre event,long targetToken){
        if(event.getLogicalSide()!=LogicalSide.SERVER||event.isCanceled()||!(event.getAttacker() instanceof ServerPlayer p)||!live(p)||event.getHurtEntity()==null||event.getGunId()==null||event.getHurtEntity().level()!=p.level())return;
        effects.outgoing(session,world(p),p.getUUID(),event.getHurtEntity().getUUID(),targetToken,event.getGunId().toString(),event.getBaseAmount()).ifPresent(d->event.setBaseAmount((float)d));
    }
    /** Use once per managed player per server tick. Clear before snapshot restoration or logout. */
    public void tick(ServerPlayer p,long tick){
        if(!live(p)){clear(p);return;}
        var perks=effects.perks(session,world(p),p.getUUID());var a=p.getAttribute(Attributes.MOVEMENT_SPEED);
        if(a!=null){double amount=perks.speedFactor()-1;var old=a.getModifier(SPEED);
            if(old==null||Double.compare(old.amount(),amount)!=0||amount==0){if(old!=null)a.removeModifier(SPEED);if(amount!=0)a.addTransientModifier(new AttributeModifier(SPEED,amount,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));}}
        double heal=effects.healing(session,world(p),p.getUUID(),tick,p.getHealth(),p.getMaxHealth());if(heal>0)p.setHealth((float)Math.min(p.getMaxHealth(),p.getHealth()+heal));
    }
    /** Runtime must apply only once, on reducible damage, without stacking an equivalent resistance effect. */
    public double resistance(ServerPlayer p){return live(p)?effects.perks(session,world(p),p.getUUID()).reducibleDamageFactor():1;}
    public void clear(ServerPlayer p){var a=p.getAttribute(Attributes.MOVEMENT_SPEED);if(a!=null&&a.getModifier(SPEED)!=null)a.removeModifier(SPEED);}
}
