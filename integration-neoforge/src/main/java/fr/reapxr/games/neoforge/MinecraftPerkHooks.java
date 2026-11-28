package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.ArenaPerkProjection;
import fr.reapxr.games.core.MilitaryMatchController;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import java.util.Objects;
import java.util.Optional;

/** Candidate for NeoForge 1.21.1; must be compiled and wired by the central arena adapter.
 * Only a transient, namespaced movement modifier is installed. No base attributes or food are edited. */
public final class MinecraftPerkHooks {
    private static final ResourceLocation MOVEMENT=ResourceLocation.fromNamespaceAndPath("reapxr","military_agility");
    private final MilitaryMatchController controller;
    public MinecraftPerkHooks(MilitaryMatchController controller){this.controller=Objects.requireNonNull(controller);}
    public Optional<ArenaPerkProjection> current(LivingEntity entity){
        if(entity==null||entity.level().isClientSide()||!entity.isAlive())return Optional.empty();
        var session=controller.active();if(session.isEmpty())return Optional.empty();
        return controller.arenaPerks(session.get().id(),entity.getUUID(),entity.level().dimension().location().toString());
    }
    /** Call on the server thread for every managed fighter; clear before survival restoration, logout or removal. */
    public void syncMovement(LivingEntity entity){
        var attribute=entity.getAttribute(Attributes.MOVEMENT_SPEED);if(attribute==null)return;
        double amount=current(entity).map(ArenaPerkProjection::movementFactor).orElse(1d)-1d;
        var old=attribute.getModifier(MOVEMENT);
        if(old!=null&&Double.compare(old.amount(),amount)==0&&amount!=0)return;
        if(old!=null)attribute.removeModifier(MOVEMENT);
        if(amount!=0)attribute.addTransientModifier(new AttributeModifier(MOVEMENT,amount,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
    public void clearMovement(LivingEntity entity){
        var attribute=entity.getAttribute(Attributes.MOVEMENT_SPEED);if(attribute!=null&&attribute.getModifier(MOVEMENT)!=null)attribute.removeModifier(MOVEMENT);
    }
    /** For validated reload/switch duration at start of an action, not repeated each tick. */
    public int reloadTicks(LivingEntity entity,int base){return current(entity).map(p->p.reloadTicks(base)).orElse(base);}
    public int switchTicks(LivingEntity entity,int base){return current(entity).map(p->p.switchTicks(base)).orElse(base);}
    /** Native stamina adapter may skip only its sprint drain. Do not refill vanilla hunger or alter other mods globally. */
    public boolean infiniteSprint(LivingEntity entity){return current(entity).map(ArenaPerkProjection::infiniteSprint).orElse(false);}
}
