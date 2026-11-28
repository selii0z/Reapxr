package fr.reapxr.games.neoforge;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.*;
import com.tacz.guns.api.item.builder.*;
import fr.reapxr.games.zombies.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import java.util.*;

/** Native candidate, not compiled. Called only by the authenticated run's commerce port on the server thread. */
public final class ZombieTaCZPurchases {
    private ZombieTaCZPurchases(){}
    public static boolean available(ZombieShopRules.Offer o){
        if(!ZombieShopRules.OFFERS.contains(o))return false;
        var id=ResourceLocation.parse(o.taczId());
        return o.ammo()?TimelessAPI.getCommonAmmoIndex(id).isPresent():TimelessAPI.getCommonGunIndex(id).isPresent();
    }
    private static ItemStack template(ServerPlayer p,ZombieShopRules.Offer o){
        var id=ResourceLocation.parse(o.taczId());
        if(o.ammo()){
            var stack=AmmoItemBuilder.create().setId(id).setCount(1).build();var api=IAmmo.getIAmmoOrNull(stack);
            return !stack.isEmpty()&&api!=null&&id.equals(api.getAmmoId(stack))?stack:ItemStack.EMPTY;
        }
        var data=TimelessAPI.getCommonGunIndex(id).orElseThrow().getGunData();var modes=data.getFireModeSet();int capacity=data.getAmmoAmount();
        if(modes.isEmpty()||capacity<1||capacity>1000)return ItemStack.EMPTY;
        var stack=GunItemBuilder.create().setId(id).setCount(1).setAmmoCount(capacity).setFireMode(modes.getFirst()).setAmmoInBarrel(false).build(p.registryAccess());
        var gun=IGun.getIGunOrNull(stack);
        return !stack.isEmpty()&&gun!=null&&id.equals(gun.getGunId(stack))&&gun.getCurrentAmmoCount(stack)==capacity?stack:ItemStack.EMPTY;
    }
    /** Provisional initial kit: loaded Glock and 60 compatible reserve rounds. No world mutation. */
    public static List<ItemStack> stageStarter(ServerPlayer p)throws java.io.IOException{
        var gunOffer=ZombieShopRules.find(100);var ammoOffer=ZombieShopRules.find(200);
        if(!available(gunOffer)||!available(ammoOffer))throw new java.io.IOException("Missing starter kit");
        var gun=template(p,gunOffer);var ammo=template(p,ammoOffer);var api=IAmmo.getIAmmoOrNull(ammo);
        if(gun.isEmpty()||ammo.isEmpty()||api==null||!api.isAmmoOfGun(gun,ammo)||ammo.getMaxStackSize()<1)throw new java.io.IOException("Invalid starter kit");
        var out=new ArrayList<ItemStack>();out.add(gun);int remaining=60;
        while(remaining>0){var stack=ammo.copy();int n=Math.min(remaining,stack.getMaxStackSize());stack.setCount(n);out.add(stack);remaining-=n;if(out.size()>36)throw new java.io.IOException("Starter kit too large");}
        return List.copyOf(out);
    }
    public static boolean give(ServerPlayer p,ZombieShopRules.Offer o,int units){
        if(p.getServer()==null||!p.getServer().isSameThread()||p.getServer().getPlayerList().getPlayer(p.getUUID())!=p||!available(o)||units<1||units>600||!o.ammo()&&units!=1)return false;
        var t=template(p,o);if(t.isEmpty()||t.getMaxStackSize()<1)return false;
        var inv=p.getInventory();var slots=new ArrayList<ZombieInventoryPlan.Slot>();
        for(int i=0;i<36;i++){var s=inv.getItem(i);boolean empty=s.isEmpty();slots.add(new ZombieInventoryPlan.Slot(empty,!empty&&o.ammo()&&ItemStack.isSameItemSameComponents(s,t),empty?0:s.getCount(),empty?64:s.getMaxStackSize()));}
        var plan=ZombieInventoryPlan.insert(slots,units,t.getMaxStackSize());if(plan.isEmpty())return false;
        // Stage copies before mutation. No Inventory.add or world drops, no partial delivery on full inventory.
        var before=new LinkedHashMap<Integer,ItemStack>();var after=new LinkedHashMap<Integer,ItemStack>();
        for(var a:plan.orElseThrow()){var s=inv.getItem(a.index());before.put(a.index(),s.copy());var next=s.isEmpty()?t.copy():s.copy();next.setCount((s.isEmpty()?0:s.getCount())+a.units());after.put(a.index(),next);}
        try{after.forEach(inv::setItem);inv.setChanged();}catch(RuntimeException failure){before.forEach(inv::setItem);inv.setChanged();throw failure;}
        // Synchronization is a post-commit operation, not a reason to refund an already delivered item.
        return true;
    }
}
