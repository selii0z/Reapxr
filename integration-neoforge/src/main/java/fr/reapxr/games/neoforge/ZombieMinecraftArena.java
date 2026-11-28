package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.ArenaDefinition.Block;
import fr.reapxr.games.zombies.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import java.io.IOException;
import java.util.*;

/** Candidate concrete arena backend. Not compiled or activated. Requires verified ticket and mod-slot ports.
 * Shared runtime must hold the global admission lease; no second lease here. */
public final class ZombieMinecraftArena implements ZombieMinecraftHost.Arena {
    public interface Infrastructure {
        /** Atomic acquisition: false/exception leaves no tickets; hold until release, not clear. */
        boolean acquire(UUID session,Set<ZombieArenaPlan.Chunk> chunks)throws IOException;
        /** Remove only session-owned non-player objects, restore gates, freeze pending interactions. */
        void clear(UUID session)throws IOException;
        /** Idempotent release of our own tickets, not other mods' tickets. */
        void release(UUID session)throws IOException;
        /** Clear and verify only snapshotted mod slots; never touch unrelated mod data. */
        void isolateSlots(ServerPlayer player)throws IOException;
        /** Clear temporary mod slots/effects even after partial entry; must be retry-safe. */
        void cleanupSlots(ServerPlayer player)throws IOException;
    }
    private final ServerLevel level;private final UUID id;private final ZombieArenaPlan plan;private final Infrastructure infrastructure;
    private Map<UUID,Integer> roster=Map.of();private final Set<UUID> attempted=new HashSet<>(),entered=new HashSet<>(),cleaned=new HashSet<>();
    private boolean reserved,cleared;
    public ZombieMinecraftArena(ServerLevel level,UUID id,ZombieArenaPlan plan,Infrastructure infrastructure){this.level=Objects.requireNonNull(level);this.id=Objects.requireNonNull(id);this.plan=Objects.requireNonNull(plan);this.infrastructure=Objects.requireNonNull(infrastructure);}
    private void scope(UUID session)throws IOException{if(!id.equals(session)||!level.getServer().isSameThread())throw new IOException("Foreign arena/thread");}
    private boolean registered(ServerPlayer p){return p!=null&&p.getServer()==level.getServer()&&level.getServer().getPlayerList().getPlayer(p.getUUID())==p&&!p.isRemoved();}
    private boolean safe(ServerPlayer p,MinecraftWorldPort.Destination d){
        var at=BlockPos.containing(d.x(),d.y(),d.z());var box=p.getBoundingBox().move(d.x()-p.getX(),d.y()-p.getY(),d.z()-p.getZ());
        var lo=BlockPos.containing(box.minX,box.minY,box.minZ);var hi=BlockPos.containing(box.maxX,box.maxY,box.maxZ);
        return plan.bounds().contains(block(at.below()))&&plan.bounds().contains(block(lo))&&plan.bounds().contains(block(hi))&&level.hasChunkAt(lo)&&level.hasChunkAt(hi)&&level.hasChunkAt(at.below())&&level.getBlockState(at.below()).isFaceSturdy(level,at.below(),Direction.UP)&&level.noCollision(p,box);
    }
    private static Block block(BlockPos p){return new Block(p.getX(),p.getY(),p.getZ());}
    @Override public boolean reserve(UUID session,List<UUID> members)throws IOException{
        scope(session);if(reserved||cleared)return false;var next=plan.roster(members);
        for(UUID p:next.keySet())if(!registered(level.getServer().getPlayerList().getPlayer(p)))return false;
        if(!infrastructure.acquire(id,plan.chunks()))return false;roster=next;reserved=true;return true;
    }
    @Override public MinecraftWorldPort.Destination destination(UUID player,boolean shop)throws IOException{
        scope(id);Integer slot=roster.get(player);if(!reserved||cleared||slot==null)throw new IOException("No active arena destination");var p=plan.destination(slot,shop);
        return new MinecraftWorldPort.Destination(level,p.x()+.5,p.y(),p.z()+.5,0,0);
    }
    @Override public void enter(ServerPlayer p,UUID session)throws IOException{
        scope(session);if(!reserved||cleared||!registered(p)||!roster.containsKey(p.getUUID())||attempted.contains(p.getUUID()))throw new IOException("Invalid entry");
        MinecraftInventoryGuard.requireCleanMenu(p);var d=destination(p.getUUID(),false);
        if(!safe(p,d))throw new IOException("Unsafe arena entry");
        var kit=ZombieTaCZPurchases.stageStarter(p); // stage before any destructive operation
        attempted.add(p.getUUID());infrastructure.isolateSlots(p);
        var inv=p.getInventory();inv.clearContent();for(int i=0;i<kit.size();i++)inv.setItem(i,kit.get(i).copy());inv.selected=0;inv.setChanged();
        for(int i=0;i<inv.getContainerSize();i++)if(!ItemStack.matches(inv.getItem(i),i<kit.size()?kit.get(i):ItemStack.EMPTY))throw new IOException("Kit mismatch");
        p.removeAllEffects();p.setGameMode(GameType.ADVENTURE);p.setHealth(p.getMaxHealth());p.setAbsorptionAmount(0);p.getFoodData().setFoodLevel(20);p.inventoryMenu.broadcastChanges();
        MinecraftWorldPort.teleport(p,d);entered.add(p.getUUID());if(!arrived(p,false))throw new IOException("Wrong entry zone");
    }
    @Override public boolean owns(ServerPlayer p,UUID session){return reserved&&level.getServer().isSameThread()&&id.equals(session)&&registered(p)&&entered.contains(p.getUUID())&&!cleaned.contains(p.getUUID())&&p.serverLevel()==level;}
    @Override public ZombieSession.Presence presence(ServerPlayer p,UUID session){
        if(!owns(p,session)||cleared)return ZombieSession.Presence.ABSENT;var b=p.getBoundingBox();
        var lo=block(BlockPos.containing(b.minX,b.minY,b.minZ));var hi=block(BlockPos.containing(b.maxX,b.maxY,b.maxZ));return plan.zone(lo,hi);
    }
    @Override public boolean arrived(ServerPlayer p,boolean shop){return presence(p,id)==(shop?ZombieSession.Presence.SHOP:ZombieSession.Presence.ARENA);}
    @Override public void cleanup(UUID player,UUID session)throws IOException{
        scope(session);if(!reserved||!roster.containsKey(player))throw new IOException("Foreign cleanup");if(cleaned.contains(player))return;
        if(attempted.contains(player)){var p=level.getServer().getPlayerList().getPlayer(player);if(!registered(p))throw new IOException("Player offline");MinecraftInventoryGuard.requireCleanMenu(p);infrastructure.cleanupSlots(p);p.getInventory().clearContent();p.getInventory().setChanged();p.inventoryMenu.broadcastChanges();}
        cleaned.add(player);
    }
    @Override public void clear(UUID session)throws IOException{scope(session);if(!reserved||cleared)return;infrastructure.clear(id);cleared=true;}
    @Override public void release(UUID session)throws IOException{scope(session);if(!reserved)return;if(!cleared||!cleaned.containsAll(attempted))throw new IOException("Arena not cleaned");infrastructure.release(id);reserved=false;roster=Map.of();}
}
