package fr.reapxr.games.neoforge.mixin;
import fr.reapxr.games.neoforge.MinecraftInventoryGuard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.RelativeMovement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.Set;

/** Candidate direct pre-mutation hooks, covering selected-stack drops and the boolean teleport overload. */
@Mixin(ServerPlayer.class)
abstract class PlayerTravelDropMixin {
    @Inject(method="drop(Z)Z",at=@At("HEAD"),cancellable=true)
    private void reapxr$drop(boolean entireStack,CallbackInfoReturnable<Boolean> cir){
        if(!MinecraftInventoryGuard.ordinary((ServerPlayer)(Object)this))cir.setReturnValue(false);
    }
    @Inject(method="teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z",at=@At("HEAD"),cancellable=true)
    private void reapxr$travel(ServerLevel target,double x,double y,double z,Set<RelativeMovement> flags,float yaw,float pitch,CallbackInfoReturnable<Boolean> cir){
        if(target==null||!MinecraftInventoryGuard.mayTravel((ServerPlayer)(Object)this,target.dimension().location().toString()))cir.setReturnValue(false);
    }
}
