package fr.reapxr.games.neoforge.client.mixin;
import fr.reapxr.games.neoforge.client.MilitaryAllyRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(Entity.class)
abstract class AllyColorMixin {
    @Inject(method="getTeamColor",at=@At("RETURN"),cancellable=true)
    private void reapxr$allyColor(CallbackInfoReturnable<Integer> cir){
        MilitaryAllyRenderer.tag((Entity)(Object)this).ifPresent(tag->cir.setReturnValue(tag.color()));
    }
}
