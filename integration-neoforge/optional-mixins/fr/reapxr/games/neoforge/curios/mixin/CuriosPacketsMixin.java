package fr.reapxr.games.neoforge.curios.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fr.reapxr.games.neoforge.MinecraftInventoryGuard;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import top.theillusivec4.curios.common.network.server.CuriosServerPayloadHandler;

@Pseudo
@Mixin(value = CuriosServerPayloadHandler.class, remap = false)
abstract class CuriosPacketsMixin {
    @WrapOperation(
            method = {"handleOpenCurios", "handleOpenVanilla", "handlerToggleRender",
                    "handlerToggleCosmetics", "handlePage", "handleDestroyPacket"},
            at = @At(value = "INVOKE",
                    target = "Lnet/neoforged/neoforge/network/handling/IPayloadContext;enqueueWork(Ljava/lang/Runnable;)Ljava/util/concurrent/CompletableFuture;"),
            require = 6, allow = 6)
    private CompletableFuture<Void> reapxr$guardAction(IPayloadContext context, Runnable action,
                                                       Operation<CompletableFuture<Void>> enqueue) {
        return enqueue.call(context, (Runnable) () -> {
            // A request queued in survival can reach the main thread after admission or a disconnect.
            if (!(context.player() instanceof ServerPlayer player) || player.connection != context.listener()
                    || player.isRemoved() || player.getServer() == null || !player.getServer().isSameThread()
                    || player.getServer().getPlayerList().getPlayer(player.getUUID()) != player) return;
            if (MinecraftInventoryGuard.ordinary(player)) action.run();
        });
    }
}
