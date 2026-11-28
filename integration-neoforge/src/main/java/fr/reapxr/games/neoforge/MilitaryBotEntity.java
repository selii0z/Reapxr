package fr.reapxr.games.neoforge;

import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.level.Level;

/** Candidate dedicated humanoid base. Registration, renderer, attributes event and
 * native damage/loot isolation are mandatory before activation. */
public final class MilitaryBotEntity extends PathfinderMob {
    private boolean militaryActive;
    public boolean militaryActive(){return militaryActive;}
    public void militaryActive(boolean value){militaryActive=value;}
    @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource source,float amount){return false;} // model owns all military HP
    public MilitaryBotEntity(EntityType<? extends PathfinderMob> type,Level level){super(type,level);}
    public static AttributeSupplier.Builder attributes(){return Mob.createMobAttributes().add(Attributes.MAX_HEALTH,20).add(Attributes.MOVEMENT_SPEED,.27).add(Attributes.FOLLOW_RANGE,90);}
    @Override protected void registerGoals(){} // only the military scheduler may command it
    @Override public boolean removeWhenFarAway(double distance){return false;}
}
