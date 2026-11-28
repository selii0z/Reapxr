package fr.reapxr.games.neoforge;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import fr.reapxr.games.core.ArenaAmmoPolicy;
import fr.reapxr.games.core.ArenaPerkProjection;
import fr.reapxr.games.core.MilitaryMatchController;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import java.io.IOException;
import java.util.ArrayList;

/** Native candidate; caller must use controller's trusted scavengeAmmo port only.
 * No world drops, no gun creation, no mutation outside the active life. */
public final class TaCZScavenger {
    private TaCZScavenger(){}
    public static int grant(MilitaryMatchController controller,ServerPlayer player,ArenaPerkProjection requested,String gunId)throws IOException{
        if(!player.getUUID().equals(requested.fighter())||!requested.scavenges()||!player.isAlive())return 0;
        var current=controller.arenaPerks(requested.session(),requested.fighter(),player.level().dimension().location().toString());
        if(current.isEmpty()||!current.get().equals(requested))return 0;
        if(controller.equipped(requested.session(),requested.fighter()).filter(k->k.allows(gunId)).isEmpty())return 0;
        var gunKey=ResourceLocation.parse(gunId);
        var data=TimelessAPI.getCommonGunIndex(gunKey).orElseThrow(()->new IOException("Missing gun data")).getGunData();
        int capacity=data.getAmmoAmount();
        var ammoKey=data.getAmmoId();
        if(TimelessAPI.getCommonAmmoIndex(ammoKey).isEmpty())throw new IOException("Missing ammunition data");
        ItemStack sample=AmmoItemBuilder.create().setId(ammoKey).setCount(1).build();
        var api=IAmmo.getIAmmoOrNull(sample);
        if(sample.isEmpty()||api==null||!ammoKey.equals(api.getAmmoId(sample))||sample.getMaxStackSize()<1)throw new IOException("Invalid ammunition");
        var inv=player.getInventory();var original=new ArrayList<ItemStack>();var staged=new ArrayList<ItemStack>();
        int reserve=0,room=0;boolean ownsGun=false;
        for(int i=0;i<36;i++){
            var stack=inv.getItem(i);original.add(stack.copy());staged.add(stack.copy());
            var gun=IGun.getIGunOrNull(stack);if(gun!=null&&gunKey.equals(gun.getGunId(stack))&&api.isAmmoOfGun(stack,sample))ownsGun=true;
            var ammo=IAmmo.getIAmmoOrNull(stack);if(ammo!=null&&ammoKey.equals(ammo.getAmmoId(stack)))reserve=Math.addExact(reserve,stack.getCount());
            if(stack.isEmpty())room+=sample.getMaxStackSize();
            else if(ItemStack.isSameItemSameComponents(stack,sample))room+=Math.max(0,stack.getMaxStackSize()-stack.getCount());
        }
        if(!ownsGun)return 0;
        // Count offhand ammunition too; do not mutate armor or offhand slots.
        for(int i=36;i<inv.getContainerSize();i++){var stack=inv.getItem(i);var ammo=IAmmo.getIAmmoOrNull(stack);if(ammo!=null&&ammoKey.equals(ammo.getAmmoId(stack)))reserve=Math.addExact(reserve,stack.getCount());}
        int grant=ArenaAmmoPolicy.grant(capacity,reserve,room),left=grant;
        for(int pass=0;pass<2&&left>0;pass++)for(int i=0;i<36&&left>0;i++){
            var stack=staged.get(i);
            if(pass==0&&!stack.isEmpty()&&ItemStack.isSameItemSameComponents(stack,sample)){
                int n=Math.min(left,Math.max(0,stack.getMaxStackSize()-stack.getCount()));stack.grow(n);left-=n;
            }else if(pass==1&&stack.isEmpty()){
                int n=Math.min(left,sample.getMaxStackSize());var copy=sample.copy();copy.setCount(n);staged.set(i,copy);left-=n;
            }
        }
        if(left!=0)throw new IOException("Incomplete ammo staging");
        if(grant==0)return 0;
        if(!controller.arenaPerks(requested.session(),requested.fighter(),player.level().dimension().location().toString()).filter(requested::equals).isPresent())return 0;
        for(int i=0;i<36;i++)if(!ItemStack.matches(inv.getItem(i),original.get(i)))throw new IOException("Inventory changed during staging");
        for(int i=0;i<36;i++)if(!ItemStack.matches(original.get(i),staged.get(i)))inv.setItem(i,staged.get(i));
        for(int i=0;i<36;i++)if(!ItemStack.matches(inv.getItem(i),staged.get(i)))throw new IOException("Ammo verification failed; recover session");
        inv.setChanged();player.inventoryMenu.broadcastChanges();return grant;
    }
}
