package fr.reapxr.games.neoforge;

import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.level.Level;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;

/** Candidate dedicated humanoid base. Registration, renderer, attributes event and
 * native damage/loot isolation are mandatory before activation. */
public final class MilitaryBotEntity extends PathfinderMob {
    public enum WeaponPose { CARRY, AIM, RELOAD }
    private static final EntityDataAccessor<Byte> WEAPON_POSE=SynchedEntityData.defineId(MilitaryBotEntity.class,EntityDataSerializers.BYTE);
    private boolean militaryActive;
    // Server-owned, temporary reserve policy; never serialized or synchronized.
    private fr.reapxr.games.core.ArenaBotAmmo arenaAmmo;
    void configureArenaAmmo(int pack){arenaAmmo=pack>0?new fr.reapxr.games.core.ArenaBotAmmo(pack):null;}
    int recoverArenaAmmo(TaCZBotWeapons.Ammo ammo){
        return level().isClientSide||!militaryActive||arenaAmmo==null?0:
            arenaAmmo.recover(tickCount,ammo.magazine(),ammo.reserve(),ammo.busy());
    }
    private int aimUntil;
    public boolean militaryActive(){return militaryActive;}
    public void militaryActive(boolean value){militaryActive=value;if(!value){clearWeaponPose();if(arenaAmmo!=null)arenaAmmo.reset();}}
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder){
        super.defineSynchedData(builder);builder.define(WEAPON_POSE,(byte)0);
    }
    public WeaponPose weaponPose(){
        return switch(entityData.get(WEAPON_POSE)){case 1->WeaponPose.AIM;case 2->WeaponPose.RELOAD;default->WeaponPose.CARRY;};
    }
    public void showAim(){
        if(!level().isClientSide&&militaryActive){aimUntil=tickCount+12;entityData.set(WEAPON_POSE,(byte)1);}
    }
    public void clearWeaponPose(){
        if(!level().isClientSide){aimUntil=0;entityData.set(WEAPON_POSE,(byte)0);}
    }
    @Override public void tick(){
        super.tick();
        if(level().isClientSide)return;
        if(!militaryActive||com.tacz.guns.api.item.IGun.getIGunOrNull(getMainHandItem())==null){clearWeaponPose();return;}
        var operator=com.tacz.guns.api.entity.IGunOperator.fromLivingEntity(this);
        if(operator.getSynReloadState().getStateType().isReloading()||operator.getSynIsBolting()){
            entityData.set(WEAPON_POSE,(byte)2);
        }else if(tickCount<aimUntil){
            entityData.set(WEAPON_POSE,(byte)1);
        }else clearWeaponPose();
    }
    @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource source,float amount){return false;} // model owns all military HP
    public MilitaryBotEntity(EntityType<? extends PathfinderMob> type,Level level){super(type,level);}
    public static AttributeSupplier.Builder attributes(){return Mob.createMobAttributes().add(Attributes.MAX_HEALTH,20).add(Attributes.MOVEMENT_SPEED,.27).add(Attributes.FOLLOW_RANGE,90);}
    @Override protected void registerGoals(){} // only the military scheduler may command it
    @Override public boolean removeWhenFarAway(double distance){return false;}
}
