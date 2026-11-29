package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.*;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.builder.AttachmentItemBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.io.IOException;
import java.util.*;

/** Trial-only human loot. No client item IDs, no vanilla chest inventory, no drops.
 * Capacity is simulated against copies; the controller owns single-claim/cash/plates.
 * Any failure after committing an interaction requires normal snapshot recovery. */
final class MinecraftRoyaleTrialLoot {
    private final ServerLevel level;
    private final UUID session;
    private final ArenaDefinition map;
    private final SurvivalSnapshotStore snapshots;
    private final ArmoryCatalog catalog;
    private final MinecraftTrialRespawns.Entities entities;
    private final Map<UUID,ArenaDefinition.Block> drops=new LinkedHashMap<>();
    private final Map<ArenaDefinition.Block,net.minecraft.world.level.block.state.BlockState> markers=new HashMap<>();
    Optional<ArenaDefinition.Block> place(RoyaleMatch.Drop drop,GasZone.View gas)throws IOException{
        if(!level.getServer().isSameThread())throw new IOException("Foreign drop thread");
        var prior=drops.get(drop.id());
        if(prior!=null){
            if(!level.getBlockState(pos(prior)).equals(markers.get(prior)))throw new IOException("Drop marker changed");
            return Optional.of(prior);
        }
        if(gas.closed())return Optional.empty();
        var circle=gas.current();var center=circle.center();
        var candidates=new ArrayList<ArenaDefinition.Block>();
        var min=map.bounds().min();var max=map.bounds().max();
        for(int x=min.x()+2;x<max.x()-1;x+=3)for(int z=min.z()+2;z<max.z()-1;z+=3)
            if(circle.contains(new GasZone.Position(x+.5,z+.5)))candidates.add(new ArenaDefinition.Block(x,min.y()+1,z));
        candidates.sort(Comparator.comparingDouble(p->Math.hypot(p.x()+.5-center.x(),p.z()+.5-center.z())));
        var marker=switch(drop.type()){
            case LOADOUT->Blocks.BLUE_CONCRETE.defaultBlockState();
            case PUBLIC_SUPPLY->Blocks.ORANGE_CONCRETE.defaultBlockState();
            case LEGENDARY->Blocks.PURPLE_CONCRETE.defaultBlockState();
        };
        for(var p:candidates){
            if(map.chests().contains(p)||map.stations().contains(p)||map.doors().contains(p)||map.spawns().contains(p)||markers.containsKey(p))continue;
            var at=pos(p);
            if(!level.hasChunkAt(at)||!level.isPositionEntityTicking(at)||!level.getBlockState(at).is(Blocks.AIR)
                ||!level.getBlockState(at.above()).isAir()||!level.getBlockState(at.below()).isFaceSturdy(level,at.below(),net.minecraft.core.Direction.UP))continue;
            var box=new net.minecraft.world.phys.AABB(at).inflate(.5,0,.5);
            if(!level.getEntities((net.minecraft.world.entity.Entity)null,box).isEmpty())continue;
            // Keep at least one adjacent standing space for interaction.
            boolean access=false;
            for(var side:List.of(net.minecraft.core.Direction.NORTH,net.minecraft.core.Direction.SOUTH,net.minecraft.core.Direction.EAST,net.minecraft.core.Direction.WEST)){
                var adj=at.relative(side);
                if(level.hasChunkAt(adj)&&level.getBlockState(adj).isAir()&&level.getBlockState(adj.above()).isAir()
                    &&level.getBlockState(adj.below()).isFaceSturdy(level,adj.below(),net.minecraft.core.Direction.UP)){access=true;break;}
            }
            if(!access)continue;
            drops.put(drop.id(),p);markers.put(p,marker); // retain ownership even on partial write failure
            if(!level.setBlock(at,marker,3)||!level.getBlockState(at).equals(marker))throw new IOException("Drop placement failed");
            return Optional.of(p);
        }
        return Optional.empty();
    }
    private static BlockPos pos(ArenaDefinition.Block p){return new BlockPos(p.x(),p.y(),p.z());}
    void cleanup()throws IOException{
        for(var entry:List.copyOf(markers.entrySet())){
            var at=pos(entry.getKey());var actual=level.getBlockState(at);
            if(!actual.is(Blocks.AIR)){
                if(!actual.equals(entry.getValue()))throw new IOException("Foreign block at owned drop "+at);
                level.setBlock(at,Blocks.AIR.defaultBlockState(),3);
                if(!level.getBlockState(at).is(Blocks.AIR))throw new IOException("Drop cleanup failed");
            }
            markers.remove(entry.getKey());
        }
        drops.clear();
    }
    MinecraftRoyaleTrialLoot(ServerLevel level,UUID session,ArenaDefinition map,SurvivalSnapshotStore snapshots,
                           ArmoryCatalog catalog,MinecraftTrialRespawns.Entities entities){
        this.level=level;this.session=session;this.map=map;this.snapshots=snapshots;this.catalog=catalog;this.entities=entities;
    }
    private ServerPlayer player(UUID id)throws IOException{
        if(!level.getServer().isSameThread())throw new IOException("Foreign BR thread");
        var entity=entities.entity(id,true).orElse(null);
        if(!(entity instanceof ServerPlayer p)||p.isSpectator()||p.serverLevel()!=level)return null;
        if(!snapshots.read(id).filter(s->session.equals(s.session())).isPresent())throw new IOException("Missing BR survival snapshot");
        return p;
    }
    boolean reach(UUID actor,ArenaDefinition.Block location)throws IOException{
        var p=player(actor);if(p==null||location==null||!map.bounds().contains(location))return false;
        var block=new BlockPos(location.x(),location.y(),location.z());
        if(!level.hasChunkAt(block))return false;
        var state=level.getBlockState(block);
        if(!(map.chests().contains(location)&&state.is(Blocks.GOLD_BLOCK))
                &&!(map.stations().contains(location)&&state.is(Blocks.EMERALD_BLOCK))
                &&!state.equals(markers.get(location)))return false;
        var eye=p.getEyePosition();var target=Vec3.atCenterOf(block);
        if(eye.distanceToSqr(target)>4.5*4.5)return false;
        var hit=level.clip(new ClipContext(eye,target,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
        return hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(block);
    }
    private List<ItemStack> gun(ServerPlayer p,String id,List<String> accessories)throws IOException{
        catalog.validate(id,accessories,50);
        var kit=new MatchLoadouts.Kit("BR temporary loot",List.of(new MilitaryArmory.GunChoice(id,accessories)),
            Optional.empty(),Optional.empty(),Optional.empty(),Set.of(),false,false);
        return TaCZKitFactory.stage(kit,p.registryAccess());
    }
    private ItemStack accessory(String raw)throws IOException{
        var id=ResourceLocation.parse(raw);catalog.accessory(id.toString());
        var stack=AttachmentItemBuilder.create().setId(id).setCount(1).build();
        var api=IAttachment.getIAttachmentOrNull(stack);
        if(stack.isEmpty()||api==null||!id.equals(api.getAttachmentId(stack)))throw new IOException("BR accessory creation failed");
        return stack;
    }
    private List<ItemStack> stage(ServerPlayer p,RoyaleInteractions.Reward reward)throws IOException{
        if(reward instanceof RoyaleInteractions.ClassReward c){
            if(c.kit().royaleStarter()||c.kit().guns().size()>2)return List.of();
            for(var gun:c.kit().guns())catalog.validate(gun.id(),gun.attachments(),50);
            return TaCZKitFactory.stage(c.kit(),p.registryAccess());
        }
        if(reward instanceof RoyaleInteractions.OfferReward offer){
            return offer.attachment()?List.of(accessory(offer.id())):gun(p,offer.id(),List.of());
        }
        if(reward instanceof RoyaleInteractions.LootReward l){
            var chest=l.chest();var weapon=chest.weapon();
            var out=new ArrayList<>(gun(p,weapon.id(),weapon.attachments()));
            if(chest.accessory().isPresent()){
                out.add(accessory(chest.accessory().get()));
            }
            return List.copyOf(out);
        }
        if(reward instanceof RoyaleInteractions.PurchaseReward r&&r.purchase()==RoyaleEconomy.Purchase.AMMO){
            var held=p.getMainHandItem();var api=IGun.getIGunOrNull(held);
            if(api==null)return List.of();
            var staged=gun(p,api.getGunId(held).toString(),List.of());
            return staged.subList(1,staged.size());
        }
        return List.of(); // other external rewards remain disabled
    }
    private Optional<List<ItemStack>> simulate(ServerPlayer p,RoyaleInteractions.Reward reward)throws IOException{
        MinecraftInventoryGuard.requireCleanMenu(p);
        var staged=stage(p,reward);if(staged.isEmpty())return Optional.empty();
        var result=new ArrayList<ItemStack>();
        boolean replace=reward instanceof RoyaleInteractions.ClassReward;
        for(int i=0;i<36;i++)result.add(replace?ItemStack.EMPTY:p.getInventory().getItem(i).copy());
        for(var original:staged){
            var remaining=original.copy();
            for(var stack:result){
                if(remaining.isEmpty())break;
                if(!stack.isEmpty()&&ItemStack.isSameItemSameComponents(stack,remaining)){
                    int count=Math.min(remaining.getCount(),stack.getMaxStackSize()-stack.getCount());
                    if(count>0){stack.grow(count);remaining.shrink(count);}
                }
            }
            for(int i=0;i<result.size()&&!remaining.isEmpty();i++)if(result.get(i).isEmpty()){
                int count=Math.min(remaining.getCount(),remaining.getMaxStackSize());
                result.set(i,remaining.copyWithCount(count));remaining.shrink(count);
            }
            if(!remaining.isEmpty())return Optional.empty();
        }
        // Provisional trial limit: two physical guns, no overwriting existing loot.
        long guns=result.stream().filter(s->IGun.getIGunOrNull(s)!=null).count();
        if(!replace)for(int i=36;i<p.getInventory().getContainerSize();i++)if(IGun.getIGunOrNull(p.getInventory().getItem(i))!=null)guns++;
        if(guns>2)return Optional.empty();
        return Optional.of(List.copyOf(result));
    }
    boolean canDeliver(UUID actor,RoyaleInteractions.Reward reward)throws IOException{
        var p=player(actor);if(p==null)return false;
        try{return simulate(p,reward).isPresent();}
        catch(IllegalArgumentException|IOException rejected){return false;} // no debit or claim yet
    }
    void deliver(UUID actor,RoyaleInteractions.Reward reward)throws IOException{
        var p=player(actor);if(p==null)throw new IOException("BR delivery authority changed");
        var result=simulate(p,reward).orElseThrow(()->new IOException("BR delivery capacity changed"));
        var inv=p.getInventory();
        if(reward instanceof RoyaleInteractions.ClassReward){
            p.stopUsingItem();inv.clearContent();inv.selected=0;
        }
        for(int i=0;i<36;i++)inv.setItem(i,result.get(i).copy());
        for(int i=0;i<36;i++)if(!ItemStack.matches(inv.getItem(i),result.get(i)))throw new IOException("BR inventory verification failed");
        if(reward instanceof RoyaleInteractions.ClassReward)
            for(int i=36;i<inv.getContainerSize();i++)if(!inv.getItem(i).isEmpty())throw new IOException("Class replacement left old equipment");
        inv.setChanged();p.inventoryMenu.broadcastChanges();
    }
}
