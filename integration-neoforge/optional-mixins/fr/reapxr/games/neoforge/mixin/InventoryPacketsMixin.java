package fr.reapxr.games.neoforge.mixin;

import fr.reapxr.games.neoforge.MinecraftInventoryGuard;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Candidate, enable only after native verification. HEAD on the network thread is ignored:
 * vanilla's ensureRunningOnSameThread reschedules the packet and the server-thread call is gated. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class InventoryPacketsMixin {
    @Shadow public ServerPlayer player;
    private boolean reapxr$serverThread(){return player.getServer()!=null&&player.getServer().isSameThread();}
    private void reapxr$deny(CallbackInfo ci){player.containerMenu.sendAllDataToRemote();ci.cancel();}
    @Inject(method="handleContainerClick",at=@At("HEAD"),cancellable=true)
    private void reapxr$click(ServerboundContainerClickPacket packet,CallbackInfo ci){
        if(reapxr$serverThread()&&!MinecraftInventoryGuard.click(player,packet.getContainerId(),packet.getSlotNum(),packet.getButtonNum(),packet.getClickType()))reapxr$deny(ci);
    }
    @Inject(method="handlePlayerAction",at=@At("HEAD"),cancellable=true)
    private void reapxr$action(ServerboundPlayerActionPacket packet,CallbackInfo ci){
        if(!reapxr$serverThread())return;
        switch(packet.getAction()){
            case DROP_ITEM,DROP_ALL_ITEMS -> {if(!MinecraftInventoryGuard.ordinary(player))reapxr$deny(ci);}
            case SWAP_ITEM_WITH_OFFHAND -> {if(!MinecraftInventoryGuard.offhand(player))reapxr$deny(ci);}
            default -> {}
        }
    }
    @Inject(method="handleSetCreativeModeSlot",at=@At("HEAD"),cancellable=true)
    private void reapxr$creative(ServerboundSetCreativeModeSlotPacket packet,CallbackInfo ci){if(reapxr$serverThread()&&!MinecraftInventoryGuard.ordinary(player))reapxr$deny(ci);}
    @Inject(method="handlePlaceRecipe",at=@At("HEAD"),cancellable=true)
    private void reapxr$recipe(ServerboundPlaceRecipePacket packet,CallbackInfo ci){if(reapxr$serverThread()&&!MinecraftInventoryGuard.ordinary(player))reapxr$deny(ci);}
    @Inject(method="handleContainerButtonClick",at=@At("HEAD"),cancellable=true)
    private void reapxr$button(ServerboundContainerButtonClickPacket packet,CallbackInfo ci){if(reapxr$serverThread()&&!MinecraftInventoryGuard.ordinary(player))reapxr$deny(ci);}
    @Inject(method="handleSelectTrade",at=@At("HEAD"),cancellable=true)
    private void reapxr$trade(ServerboundSelectTradePacket packet,CallbackInfo ci){if(reapxr$serverThread()&&!MinecraftInventoryGuard.ordinary(player))reapxr$deny(ci);}
}
