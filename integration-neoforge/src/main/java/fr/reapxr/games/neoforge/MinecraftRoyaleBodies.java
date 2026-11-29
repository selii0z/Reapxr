package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import java.io.IOException;
import java.util.*;

/** Candidate, not registered or compiled. Separate tags and no gear/loot. The central
 * binding must implement authenticated login handoff, position capture and event routing. */
public final class MinecraftRoyaleBodies implements RoyaleBodyBridge.World<MilitaryBotEntity> {
    public interface Binding {
        /** Last trusted position of the disconnected player, in this session's mounted level. */
        Optional<BotBrain.Pos> parkedPosition(RoyaleBodyBridge.Lease lease)throws IOException;
        MilitaryBotEntity newBody(ServerLevel level)throws IOException;
        /** Commit a verified resume, consuming the body without drops. False changes nothing.
         * Empty body is an eliminated player: resume as spectator. No kit issuance. */
        boolean resume(RoyaleBodyBridge.Lease lease,Optional<MilitaryBotEntity> body,RoyaleBodyBridge.Projection state)throws IOException;
    }
    private static final String TAG="reapxr.royale_body";
    public static boolean isBody(net.minecraft.world.entity.Entity entity){return entity!=null&&entity.getTags().contains(TAG);}
    private final Map<UUID,MilitaryBotEntity> handles=new HashMap<>();
    private final Map<UUID,BotBrain.Pos> anchors=new HashMap<>();
    private final ServerLevel level;private final ArenaDefinition.Bounds bounds;private final Binding binding;
    public MinecraftRoyaleBodies(ServerLevel level,ArenaDefinition.Bounds bounds,Binding binding){this.level=Objects.requireNonNull(level);this.bounds=Objects.requireNonNull(bounds);this.binding=Objects.requireNonNull(binding);}
    private static String session(RoyaleBodyBridge.Lease l){return "reapxr.session."+l.session();}
    private static String owner(RoyaleBodyBridge.Lease l){return "reapxr.owner."+l.owner();}
    private boolean inside(BlockPos p){return bounds.contains(new ArenaDefinition.Block(p.getX(),p.getY(),p.getZ()))&&level.hasChunkAt(p);}
    private boolean tagged(RoyaleBodyBridge.Lease l,MilitaryBotEntity e){return e.level()==level&&e.getUUID().equals(l.entity())&&e.getTags().containsAll(Set.of(TAG,session(l),owner(l)));}
    public Optional<MilitaryBotEntity> create(RoyaleBodyBridge.Lease l,RoyaleBodyBridge.Projection state)throws IOException{
        var loc=binding.parkedPosition(l);if(loc.isEmpty())return Optional.empty();var pos=loc.get();var p=BlockPos.containing(pos.x(),pos.y(),pos.z());
        if(!inside(p)||!inside(p.above())||!inside(p.below())||level.getEntity(l.entity())!=null)throw new IOException("Invalid body position");
        var e=Objects.requireNonNull(binding.newBody(level));if(e.level()!=level||e.isRemoved()||level.getEntity(e.getUUID())!=null)throw new IOException("Invalid body factory");
        e.setUUID(l.entity());e.addTag(TAG);e.addTag(session(l));e.addTag(owner(l));e.militaryActive(false);e.setNoAi(true);e.setNoGravity(true);e.setSilent(true);e.setCanPickUpLoot(false);e.setPersistenceRequired();e.setInvulnerable(true);
        for(var slot:EquipmentSlot.values()){e.setItemSlot(slot,ItemStack.EMPTY);e.setDropChance(slot,0f);}
        e.moveTo(pos.x(),pos.y(),pos.z(),0f,0f);e.setHealth(state.nativeHealth(e.getMaxHealth()));
        if(!level.noCollision(e))throw new IOException("Body spawn obstructed");
        handles.put(l.entity(),e);anchors.put(l.entity(),pos);
        try{if(!level.addFreshEntity(e))throw new IOException("Body creation refused");}catch(IOException|RuntimeException ex){e.discard();throw ex;}
        return Optional.of(e);
    }
    public boolean present(RoyaleBodyBridge.Lease l,MilitaryBotEntity e){return tagged(l,e)&&!e.isRemoved();}
    public boolean valid(RoyaleBodyBridge.Lease l,MilitaryBotEntity e){return tagged(l,e)&&!e.isRemoved()&&level.getEntity(l.entity())==e&&inside(e.blockPosition());}
    public void project(RoyaleBodyBridge.Lease l,MilitaryBotEntity e,RoyaleBodyBridge.Projection state)throws IOException{
        if(!valid(l,e)||!state.active())throw new IOException("Invalid body projection");e.militaryActive(false);e.getNavigation().stop();var pos=anchors.get(l.entity());if(pos==null)throw new IOException("Missing anchor");e.moveTo(pos.x(),pos.y(),pos.z(),0f,0f);e.setDeltaMovement(0,0,0);e.setHealth(state.nativeHealth(e.getMaxHealth()));
    }
    public boolean resume(RoyaleBodyBridge.Lease l,Optional<MilitaryBotEntity> body,RoyaleBodyBridge.Projection state)throws IOException{
        if(body.isPresent()&&!valid(l,body.get()))throw new IOException("Invalid resume body");boolean result=binding.resume(l,body,state);if(result&&body.map(MilitaryBotEntity::isRemoved).orElse(true)){handles.remove(l.entity());anchors.remove(l.entity());}return result;
    }
    public void discard(RoyaleBodyBridge.Lease l)throws IOException{
        var e=handles.get(l.entity());if(e==null){var found=level.getEntity(l.entity());if(found==null)return;if(!(found instanceof MilitaryBotEntity mob))throw new IOException("Foreign entity");e=mob;}if(!tagged(l,e)||(level.getEntity(l.entity())!=null&&level.getEntity(l.entity())!=e))throw new IOException("Foreign entity");e.militaryActive(false);e.discard();if(!e.isRemoved())throw new IOException("Body removal failed");handles.remove(l.entity());anchors.remove(l.entity());
    }
}
