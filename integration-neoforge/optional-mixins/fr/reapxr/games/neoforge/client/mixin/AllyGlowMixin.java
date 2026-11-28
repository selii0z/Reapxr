package fr.reapxr.games.neoforge.client.mixin;
import fr.reapxr.games.neoforge.client.MilitaryAllyRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(Minecraft.class)
abstract class AllyGlowMixin {
    @Inject(method="shouldEntityAppearGlowing",at=@At("RETURN"),cancellable=true)
    private void reapxr$allyGlow(Entity entity,CallbackInfoReturnable<Boolean> cir){
        if(MilitaryAllyRenderer.tag(entity).isPresent())cir.setReturnValue(true);
    }
}
