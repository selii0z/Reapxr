package fr.reapxr.games.neoforge;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.item.IGun;
import fr.reapxr.games.core.MatchLoadouts;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import java.io.IOException;

/** Candidate TaCZ 1.2.0 adapter; use only for dedicated temporary military mobs.
 * Gun events must be registered before firing. No manual hit or XP generation. */
public final class TaCZBotWeapons {
    private TaCZBotWeapons(){}
    public record Ammo(int magazine,int reserve,boolean busy){}
    /** Stage the authorized primary gun; use TaCZ's native finite dummy-ammo reserve.
     * Inventory-fed weapons require a separate item capability and are refused here. */
    public static void equip(MilitaryBotEntity bot,MatchLoadouts.Kit kit)throws IOException{
        equip(bot,kit,false);
    }
    public static void equip(MilitaryBotEntity bot,MatchLoadouts.Kit kit,boolean arena)throws IOException{
        var staged=TaCZKitFactory.stage(kit,bot.registryAccess());
        ItemStack stack=staged.getFirst();IGun gun=IGun.getIGunOrNull(stack);
        if(gun==null||!kit.allows(gun.getGunId(stack).toString())||gun.useInventoryAmmo(stack))throw new IOException("Unsupported bot gun");
        int reserve=Math.multiplyExact(gun.getCurrentAmmoCount(stack),2);
        gun.setMaxDummyAmmoAmount(stack,reserve);gun.setDummyAmmoAmount(stack,reserve);
        if(!gun.useDummyAmmo(stack)||gun.getDummyAmmoAmount(stack)!=reserve)throw new IOException("Bot reserve creation failed");
        suspend(bot);bot.setItemSlot(EquipmentSlot.MAINHAND,stack);bot.setDropChance(EquipmentSlot.MAINHAND,0);
        bot.configureArenaAmmo(arena?reserve:0);
        IGunOperator.fromLivingEntity(bot).draw(bot::getMainHandItem);
    }
    public static Ammo ammo(MilitaryBotEntity bot)throws IOException{
        var stack=bot.getMainHandItem();var gun=IGun.getIGunOrNull(stack);if(gun==null||!gun.useDummyAmmo(stack))throw new IOException("Missing bot weapon");
        var op=IGunOperator.fromLivingEntity(bot);
        return new Ammo(gun.getCurrentAmmoCount(stack)+(gun.hasBulletInBarrel(stack)?1:0),gun.getDummyAmmoAmount(stack),op.getSynReloadState().getStateType().isReloading()||op.getSynIsBolting()||op.getSynDrawCoolDown()>0);
    }
    /** Supply only the existing authorized weapon's dummy reserve, never its
     * magazine or a physical item. Called from authenticated server observation. */
    static Ammo observeAmmo(MilitaryBotEntity bot)throws IOException{
        var a=ammo(bot);
        int pack=bot.recoverArenaAmmo(a);
        if(pack==0)return a;
        var stack=bot.getMainHandItem();var gun=IGun.getIGunOrNull(stack);
        if(gun==null||!gun.useDummyAmmo(stack)||a.magazine()!=0||a.reserve()!=0||a.busy())
            throw new IOException("Unexpected arena supply state");
        gun.setDummyAmmoAmount(stack,pack);
        if(gun.getDummyAmmoAmount(stack)!=pack)throw new IOException("Arena bot supply refused");
        return ammo(bot);
    }
    public static void fire(MilitaryBotEntity bot,LivingEntity target,double error)throws IOException{
        if(!bot.militaryActive()||!target.isAlive()||bot.level()!=target.level()||!bot.hasLineOfSight(target)||!Double.isFinite(error)||error<1||error>14)return;
        // Friendly/arena membership must already be revalidated by MinecraftBotWorld.
        var op=IGunOperator.fromLivingEntity(bot);var a=ammo(bot);if(a.busy()||a.magazine()==0)return;
        bot.showAim();
        if(op.getSynShootCoolDown()>0)return;
        // Track the body smoothly; random spread applies to the actual virtual shot,
        // not to the rendered head direction every time the scheduler runs.
        var delta=target.position().add(0,target.getBbHeight()*.65,0).subtract(bot.getEyePosition());
        double horizontal=Math.hypot(delta.x,delta.z);if(delta.lengthSqr()<.001)return;
        float pitch=(float)(-Math.toDegrees(Math.atan2(delta.y,horizontal))+(bot.getRandom().nextDouble()*2-1)*error);
        float yaw=(float)(Math.toDegrees(Math.atan2(delta.z,delta.x))-90+(bot.getRandom().nextDouble()*2-1)*error);
        pitch=Math.max(-90,Math.min(90,pitch));final float p=pitch,y=yaw;
        float visualYaw=(float)(Math.toDegrees(Math.atan2(delta.z,delta.x))-90);
        float visualPitch=(float)-Math.toDegrees(Math.atan2(delta.y,horizontal));
        bot.setXRot(visualPitch);bot.setYRot(visualYaw);bot.setYHeadRot(visualYaw);bot.setYBodyRot(visualYaw);
        ShootResult result=op.shoot(()->p,()->y);
        if(result==ShootResult.NEED_BOLT)op.bolt();
        else if(result==ShootResult.NOT_DRAW||result==ShootResult.NOT_GUN||result==ShootResult.ID_NOT_EXIST||result==ShootResult.UNKNOWN_FAIL)throw new IOException("TaCZ bot shot refused: "+result);
    }
    public static void reload(MilitaryBotEntity bot)throws IOException{
        if(!bot.militaryActive())return;var a=ammo(bot);var op=IGunOperator.fromLivingEntity(bot);
        if(!a.busy()&&a.reserve()>0&&op.getSynShootCoolDown()<=0)op.reload();
    }
    public static void suspend(MilitaryBotEntity bot){
        bot.clearWeaponPose();
        var op=IGunOperator.fromLivingEntity(bot);if(op.getSynReloadState().getStateType().isReloading())op.cancelReload();op.aim(false);
    }
}
