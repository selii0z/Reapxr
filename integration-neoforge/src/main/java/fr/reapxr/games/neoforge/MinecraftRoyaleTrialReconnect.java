package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import java.io.IOException;
import java.util.*;

/** In-memory temporary inventory handoff only. The durable survival snapshot remains
 * authoritative for any interrupted match or server restart. No fresh kit on resume. */
final class MinecraftRoyaleTrialReconnect implements MinecraftRoyaleBodies.Binding {
    private record Parked(BotBrain.Pos position,float yaw,float pitch,int selected,List<ItemStack> inventory){}
    private final ServerLevel level;
    private final UUID session;
    private final ArenaDefinition map;
    private final SurvivalSnapshotStore snapshots;
    private final Map<UUID,Parked> parked=new HashMap<>();
    MinecraftRoyaleTrialReconnect(ServerLevel level,UUID session,ArenaDefinition map,SurvivalSnapshotStore snapshots){
        this.level=level;this.session=session;this.map=map;this.snapshots=snapshots;
    }
    private void thread()throws IOException{
        if(!level.getServer().isSameThread())throw new IOException("Foreign BR reconnect thread");
    }
    private boolean snapshot(UUID id)throws IOException{return snapshots.read(id).filter(s->session.equals(s.session())).isPresent();}
    void capture(ServerPlayer p)throws IOException{
        thread();
        var id=p.getUUID();
        if(p.serverLevel()!=level||p.isRemoved()||level.getServer().getPlayerList().getPlayer(id)!=p
                ||level.getEntity(id)!=p||!snapshot(id))throw new IOException("Foreign BR logout");
        MinecraftInventoryGuard.requireCleanMenu(p);
        var position=new BotBrain.Pos(p.getX(),p.getY(),p.getZ());
        if(!PhysicalMatchFrame.inside(map.bounds(),position))throw new IOException("Logout outside BR bounds");
        var inv=p.getInventory();var items=new ArrayList<ItemStack>();
        for(int i=0;i<inv.getContainerSize();i++)items.add(inv.getItem(i).copy());
        if(inv.selected<0||inv.selected>8)throw new IOException("Invalid selected slot");
        if(parked.putIfAbsent(id,new Parked(position,p.getYRot(),p.getXRot(),inv.selected,List.copyOf(items)))!=null)
            throw new IOException("Duplicate logout snapshot");
    }
    void forget(UUID id){parked.remove(id);}
    private Parked require(RoyaleBodyBridge.Lease lease)throws IOException{
        thread();
        if(!session.equals(lease.session())||!snapshot(lease.owner()))throw new IOException("Foreign body lease");
        var state=parked.get(lease.owner());if(state==null)throw new IOException("Missing temporary logout state");
        return state;
    }
    @Override public Optional<BotBrain.Pos> parkedPosition(RoyaleBodyBridge.Lease lease)throws IOException{
        return Optional.of(require(lease).position());
    }
    @Override public MilitaryBotEntity newBody(ServerLevel target)throws IOException{
        thread();if(target!=level)throw new IOException("Foreign body dimension");return MilitaryEntities.create(target);
    }
    @Override public boolean resume(RoyaleBodyBridge.Lease lease,Optional<MilitaryBotEntity> body,RoyaleBodyBridge.Projection state)throws IOException{
        var saved=require(lease);var p=level.getServer().getPlayerList().getPlayer(lease.owner());
        if(p==null||p.isRemoved()||!p.isAlive()||p.getInventory().getContainerSize()!=saved.inventory().size())return false;
        MinecraftInventoryGuard.requireCleanMenu(p);
        if(body.isPresent()!=state.active())throw new IOException("Inconsistent body life");
        var position=body.map(b->new BotBrain.Pos(b.getX(),b.getY(),b.getZ())).orElse(saved.position());
        if(!PhysicalMatchFrame.inside(map.bounds(),position))return false;
        var at=net.minecraft.core.BlockPos.containing(position.x(),position.y(),position.z());
        if(!level.isPositionEntityTicking(at))return false;
        // Commit from this point: failures must trigger recovery, not retry this handoff.
        if(body.isPresent()){
            var e=body.get();e.discard();if(!e.isRemoved())throw new IOException("Body consume failed");
        }
        p.setCamera(p);p.stopUsingItem();p.setSprinting(false);p.setForcedPose(null);
        MinecraftWorldPort.teleport(p,new MinecraftWorldPort.Destination(level,position.x(),position.y(),position.z(),saved.yaw(),saved.pitch()));
        p.setDeltaMovement(0,0,0);p.fallDistance=0;
        var inv=p.getInventory();inv.clearContent();
        if(state.active())for(int i=0;i<saved.inventory().size();i++)inv.setItem(i,saved.inventory().get(i).copy());
        inv.selected=saved.selected();
        for(int i=0;i<inv.getContainerSize();i++)if(!ItemStack.matches(inv.getItem(i),state.active()?saved.inventory().get(i):ItemStack.EMPTY))
            throw new IOException("Temporary inventory handoff mismatch");
        var mode=state.active()?GameType.ADVENTURE:GameType.SPECTATOR;
        p.setGameMode(mode);if(p.gameMode.getGameModeForPlayer()!=mode)throw new IOException("BR resume mode refused");
        p.setForcedPose(state.life()==RoyaleMatch.Life.DOWNED?Pose.SWIMMING:null);
        if(state.active())p.setHealth(state.nativeHealth(p.getMaxHealth()));
        inv.setChanged();p.inventoryMenu.broadcastChanges();parked.remove(lease.owner());
        return true;
    }
}
