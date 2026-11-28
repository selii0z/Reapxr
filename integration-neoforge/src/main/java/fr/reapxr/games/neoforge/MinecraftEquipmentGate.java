package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.EquipmentIsolation;
import fr.reapxr.games.core.MilitaryMatchController;
import net.minecraft.server.level.ServerPlayer;
import java.util.Objects;
import java.util.UUID;

/** Candidate, pre-mutation only. Native identity and model life must both agree. */
public final class MinecraftEquipmentGate {
    public interface Presence {
        /** Return the physical session only if its dimension, instance, registration and bounds match. */
        UUID physicalSession(ServerPlayer player) throws java.io.IOException;
    }
    private final MilitaryMatchController controller;
    private final Presence presence;
    private final ZombieNativeAuthority zombies;
    public MinecraftEquipmentGate(MilitaryMatchController controller,Presence presence){
        this(controller,presence,null);
    }
    /** Optional native Zombies authority; omit until shared protection is fully installed. */
    public MinecraftEquipmentGate(MilitaryMatchController controller,Presence presence,ZombieNativeAuthority zombies){
        this.controller=Objects.requireNonNull(controller);this.presence=Objects.requireNonNull(presence);this.zombies=zombies;
    }
    public EquipmentIsolation.State state(ServerPlayer player){
        if(player==null||player.getServer()==null||!player.getServer().isSameThread())return EquipmentIsolation.State.LOCKED;
        try{
            if(player.isRemoved()||player.getServer().getPlayerList().getPlayer(player.getUUID())!=player)return EquipmentIsolation.State.LOCKED;
            var state=controller.equipmentState(player.getUUID(),presence.physicalSession(player),player.serverLevel().dimension().location().toString());
            if(state==EquipmentIsolation.State.LOCKED&&zombies!=null&&zombies.equipment(player))return EquipmentIsolation.State.MATCH;
            return state;
        }catch(Exception failure){return EquipmentIsolation.State.LOCKED;}
    }
    public boolean protectedDimension(String dimension){return controller.scoped(null,Objects.requireNonNull(dimension));}
    public boolean allow(ServerPlayer player,EquipmentIsolation.Action action){return EquipmentIsolation.allow(state(player),action);}
}
