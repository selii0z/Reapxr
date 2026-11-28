package fr.reapxr.games.neoforge;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.*;
import com.tacz.guns.api.item.builder.*;
import fr.reapxr.games.core.MatchLoadouts;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import java.io.IOException;
import java.util.*;

/** Native candidate for TaCZ 1.2.0. Stage all stacks before clearing any inventory.
 * Two reserve base magazines per weapon (provisional). No dummy ammo, no external packs.
 * Model owns tactical/offensive charges; this factory creates guns and ammunition only. */
public final class TaCZKitFactory {
    private TaCZKitFactory(){}
    public static List<ItemStack> stage(MatchLoadouts.Kit kit,HolderLookup.Provider registries)throws IOException{
        var guns=new ArrayList<ItemStack>();var ammunition=new ArrayList<ItemStack>();
        for(var choice:kit.guns()){
            var id=ResourceLocation.parse(choice.id());
            var data=TimelessAPI.getCommonGunIndex(id).orElseThrow(()->new IOException("Missing TaCZ gun "+id)).getGunData();
            int capacity=data.getAmmoAmount();var modes=data.getFireModeSet();
            if(capacity<1||capacity>1000||modes.isEmpty())throw new IOException("Invalid gun data "+id);
            var stack=GunItemBuilder.create().setId(id).setCount(1).setAmmoCount(capacity).setFireMode(modes.getFirst()).setAmmoInBarrel(false).build(registries);
            var gun=IGun.getIGunOrNull(stack);
            if(stack.isEmpty()||gun==null||!id.equals(gun.getGunId(stack))||gun.getCurrentAmmoCount(stack)!=capacity)throw new IOException("Gun creation failed "+id);
            var occupied=new HashSet<Object>();
            for(String raw:choice.attachments()){
                var aid=ResourceLocation.parse(raw);var attachment=AttachmentItemBuilder.create().setId(aid).setCount(1).build();var api=IAttachment.getIAttachmentOrNull(attachment);
                if(attachment.isEmpty()||api==null||!aid.equals(api.getAttachmentId(attachment))||!occupied.add(api.getType(attachment))||!gun.allowAttachment(stack,attachment))throw new IOException("TaCZ rejected attachment "+aid);
                gun.installAttachment(registries,stack,attachment);
                if(!aid.equals(gun.getAttachmentId(stack,api.getType(attachment))))throw new IOException("Attachment installation failed "+aid);
            }
            gun.setAttachmentLock(stack,true);
            guns.add(stack);
            var ammoId=data.getAmmoId();if(TimelessAPI.getCommonAmmoIndex(ammoId).isEmpty())throw new IOException("Missing ammunition "+ammoId);
            int remaining=capacity*2;
            while(remaining>0){
                var ammo=AmmoItemBuilder.create().setId(ammoId).setCount(1).build();var api=IAmmo.getIAmmoOrNull(ammo);
                if(ammo.isEmpty()||api==null||!ammoId.equals(api.getAmmoId(ammo))||!api.isAmmoOfGun(ammo,stack)||ammo.getMaxStackSize()<1)throw new IOException("Ammo creation failed "+ammoId);
                int count=Math.min(remaining,ammo.getMaxStackSize());ammo.setCount(count);ammunition.add(ammo);remaining-=count;
                if(guns.size()+ammunition.size()>36)throw new IOException("Kit too large");
            }
        }
        guns.addAll(ammunition);if(guns.size()>36)throw new IOException("Kit too large");return List.copyOf(guns);
    }
}
