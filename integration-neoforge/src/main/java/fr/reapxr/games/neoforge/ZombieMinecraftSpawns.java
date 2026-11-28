package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.ArenaDefinition;
import fr.reapxr.games.zombies.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.monster.Zombie;
import java.util.*;
import static fr.reapxr.games.zombies.ZombieSpawnBridge.*;

/** Native candidate, not compiled or registered. One port per isolated arena. The runtime must
 * keep its chunks loaded, suppress vanilla loot/damage/XP outside managed combat, provide targeting
 * and remove persisted orphans before opening the arena. Zombies start inert; ZombieMinecraftCombat may activate them only after runtime guard installation. */
public final class ZombieMinecraftSpawns implements Port {
    private static final String TAG="reapxr.zombie";
    private final ServerLevel level;
    private final UUID session;
    private final ArenaDefinition.Bounds bounds;
    private final List<BlockPos> points;
    private final Map<Identity,Zombie> owned=new HashMap<>();
    private int cursor;
    public ZombieMinecraftSpawns(ServerLevel level,UUID session,ArenaDefinition.Bounds bounds,List<BlockPos> points){
        this.level=Objects.requireNonNull(level);this.session=Objects.requireNonNull(session);this.bounds=Objects.requireNonNull(bounds);this.points=points.stream().map(BlockPos::immutable).distinct().toList();
        if(this.points.isEmpty())throw new IllegalArgumentException("spawn points");
    }
    private boolean scoped(Identity id){return level.getServer().isSameThread()&&session.equals(id.session())&&level.dimension().location().toString().equals(id.world());}
    private boolean inside(BlockPos p){return bounds.contains(new ArenaDefinition.Block(p.getX(),p.getY(),p.getZ()))&&level.hasChunkAt(p);}
    private static String tag(Identity id){return "reapxr.zombie."+id.session()+"."+id.token();}
    private boolean matches(Zombie z,Identity id){return z.level()==level&&z.getUUID().equals(id.entity())&&z.getTags().contains(TAG)&&z.getTags().contains(tag(id));}
    private static void attribute(Zombie z,net.minecraft.core.Holder<Attribute> key,double value){var a=z.getAttribute(key);if(a==null)throw new IllegalStateException("missing zombie attribute");a.setBaseValue(value);}
    private static double base(Zombie z,net.minecraft.core.Holder<Attribute> key){var a=z.getAttribute(key);if(a==null)throw new IllegalStateException("missing zombie attribute");return a.getBaseValue();}
    @Override public boolean spawn(Identity id,ZombieRun.Spawn req){
        if(!scoped(id)||id.token()!=req.token()||owned.containsKey(id)||level.getEntity(id.entity())!=null)return false;
        Zombie z=EntityType.ZOMBIE.create(level);if(z==null)return false;
        z.setUUID(id.entity());z.addTag(TAG);z.addTag(tag(id));z.setBaby(false);z.setPersistenceRequired();z.setCanPickUpLoot(false);z.setNoAi(true);
        var v=req.variant();attribute(z,Attributes.MAX_HEALTH,Math.min(1024,base(z,Attributes.MAX_HEALTH)*req.healthMultiplier()*v.health));
        attribute(z,Attributes.MOVEMENT_SPEED,base(z,Attributes.MOVEMENT_SPEED)*v.speed);attribute(z,Attributes.ARMOR,base(z,Attributes.ARMOR)+v.armor);
        attribute(z,Attributes.ATTACK_DAMAGE,base(z,Attributes.ATTACK_DAMAGE)*v.attack);attribute(z,Attributes.SCALE,v.scale);
        z.setHealth(z.getMaxHealth());z.setCustomName(Component.literal(v.label));z.setCustomNameVisible(v==ZombieRules.Variant.BOSS);
        for(var slot:EquipmentSlot.values())z.setDropChance(slot,0f);
        boolean placed=false;
        for(int i=0;i<points.size();i++){
            var p=points.get(cursor);cursor=(cursor+1)%points.size();
            if(!inside(p)||!inside(p.below())||!inside(p.above())||!level.getBlockState(p.below()).isFaceSturdy(level,p.below(),Direction.UP))continue;
            z.moveTo(p.getX()+.5,p.getY(),p.getZ()+.5,0,0);
            var b=z.getBoundingBox();
            if(!inside(BlockPos.containing(b.minX,b.minY,b.minZ))||!inside(BlockPos.containing(b.maxX,b.maxY,b.maxZ))||!level.noCollision(z))continue;
            placed=true;break;
        }
        if(!placed)return false;
        // Record before insertion so a partial native failure is recoverable by the bridge.
        owned.put(id,z);if(!level.addFreshEntity(z))return false;return level.getEntity(id.entity())==z;
    }
    @Override public Presence presence(Identity id){
        if(!scoped(id))return Presence.UNKNOWN;
        var known=owned.get(id);var actual=level.getEntity(id.entity());
        if(actual!=null)return known==actual&&matches(known,id)?Presence.LIVE:Presence.UNKNOWN;
        if(known==null)return Presence.ABSENT;
        var reason=known.getRemovalReason();
        return reason==Entity.RemovalReason.DISCARDED||reason==Entity.RemovalReason.KILLED?Presence.ABSENT:Presence.UNKNOWN;
    }
    @Override public boolean remove(Identity id){
        if(!scoped(id))return false;
        var known=owned.get(id);var actual=level.getEntity(id.entity());
        if(actual!=null){if(known!=actual||!matches(known,id))return false;known.discard();}
        else if(known!=null&&!known.isRemoved()&&matches(known,id))known.discard();
        if(presence(id)!=Presence.ABSENT)return false;
        owned.remove(id);return true;
    }
    /** Resolve only the exact registered object; tags alone are not authorization. */
    public Optional<Identity> identify(LivingEntity entity){
        if(entity==null||entity.level()!=level)return Optional.empty();
        return owned.entrySet().stream().filter(e->e.getValue()==entity&&scoped(e.getKey())&&matches(e.getValue(),e.getKey())).map(Map.Entry::getKey).findFirst();
    }
    public Optional<LivingEntity> zombie(UUID session,UUID entity,long token){
        if(!this.session.equals(session)||!level.getServer().isSameThread())return Optional.empty();
        var id=new Identity(session,level.dimension().location().toString(),entity,token);var z=owned.get(id);
        return z!=null&&z.isAlive()&&presence(id)==Presence.LIVE?Optional.of(z):Optional.empty();
    }
}
