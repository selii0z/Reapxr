package fr.reapxr.games.neoforge;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import java.util.*;

/** Native candidate, not compiled. Caller authenticates the session, dimension and fighter. */
public final class ZombieMaxAmmo {
    private ZombieMaxAmmo(){}
    public static boolean refill(ServerPlayer player){
        if(player==null||player.getServer()==null||!player.getServer().isSameThread()||
           player.getServer().getPlayerList().getPlayer(player.getUUID())!=player||!player.isAlive())return false;
        var inv=player.getInventory();var ammoIds=new TreeSet<ResourceLocation>(Comparator.comparing(ResourceLocation::toString));
        for(int i=0;i<36;i++){
            var stack=inv.getItem(i);var gun=IGun.getIGunOrNull(stack);
            if(gun!=null)TimelessAPI.getCommonGunIndex(gun.getGunId(stack)).ifPresent(index->{var id=index.getGunData().getAmmoId();if(id!=null)ammoIds.add(id);});
        }
        var before=new LinkedHashMap<Integer,ItemStack>();var after=new LinkedHashMap<Integer,ItemStack>();
        for(var id:ammoIds){
            if(TimelessAPI.getCommonAmmoIndex(id).isEmpty())continue;
            int empty=-1,match=-1;
            for(int i=0;i<36;i++){
                var stack=after.getOrDefault(i,inv.getItem(i));
                if(stack.isEmpty()){if(empty<0)empty=i;continue;}
                var ammo=IAmmo.getIAmmoOrNull(stack);if(ammo!=null&&id.equals(ammo.getAmmoId(stack))){match=i;break;}
            }
            int slot=match>=0?match:empty;if(slot<0)continue;
            var next=match>=0?inv.getItem(slot).copy():AmmoItemBuilder.create().setId(id).setCount(1).build();
            var api=IAmmo.getIAmmoOrNull(next);
            if(next.isEmpty()||api==null||!id.equals(api.getAmmoId(next)))continue;
            next.setCount(next.getMaxStackSize());before.put(slot,inv.getItem(slot).copy());after.put(slot,next);
        }
        try{after.forEach(inv::setItem);inv.setChanged();}catch(RuntimeException failure){before.forEach(inv::setItem);inv.setChanged();throw failure;}
        return true;
    }
}
