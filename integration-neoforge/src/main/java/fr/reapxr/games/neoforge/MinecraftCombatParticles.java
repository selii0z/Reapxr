package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import java.util.Set;
import java.util.UUID;

/** Candidate visual-only helper. Call once after a successful trusted spatial resolution,
 * with the active arena bounds and current roster, never directly from a client packet.
 * Does not spawn an explosion, set blocks, apply fire or damage, or keep chunks loaded. */
public final class MinecraftCombatParticles {
    private MinecraftCombatParticles(){}
    public static void resolved(ServerLevel level,ArenaDefinition.Bounds bounds,ArenaDefinition.Block at,ArenaEffects.WorldAction action,Set<UUID> members){
        if(!level.getServer().isSameThread())throw new IllegalStateException("Not server thread");
        if(members.size()>64||!bounds.contains(at))return;
        var cue=CombatFeedback.cue(action).orElse(null);if(cue==null)return;
        var particle=switch(cue.particle()){
            case BURST->ParticleTypes.EXPLOSION;
            case SMOKE->ParticleTypes.CAMPFIRE_COSY_SMOKE;
            case SPARK->ParticleTypes.ELECTRIC_SPARK;
            case FLAME->ParticleTypes.FLAME;
        };
        for(var player:level.players())if(CombatFeedback.visibleCue(bounds,at,player.getX(),player.getY(),player.getZ(),members.contains(player.getUUID()),player.serverLevel()==level)){
            level.sendParticles(player,particle,false,at.x()+.5,at.y()+.5,at.z()+.5,cue.count(),cue.spread(),cue.spread(),cue.spread(),cue.speed());
        }
    }
    /** Candidate native delivery. Caller must check current session and exact arena world.
     * Sends individually to current nearby participants, not a dimension-wide sound broadcast. */
    public static void emit(ServerLevel level,ArenaDefinition.Bounds bounds,SpatialCombatCues.Cue cue,Set<UUID> members){
        if(!level.getServer().isSameThread())throw new IllegalStateException("Not server thread");
        var at=cue.at();if(members.size()>64||!bounds.contains(at))return;
        for(var player:level.players()){
            if(!bounds.contains(new ArenaDefinition.Block(player.blockPosition().getX(),player.blockPosition().getY(),player.blockPosition().getZ())))continue;
            if(!CombatFeedback.visibleCue(bounds,at,player.getX(),player.getY(),player.getZ(),members.contains(player.getUUID()),player.serverLevel()==level))continue;
            cue.particles().ifPresent(p->{
                var particle=switch(p.particle()){
                    case BURST->ParticleTypes.EXPLOSION;
                    case SMOKE->ParticleTypes.CAMPFIRE_COSY_SMOKE;
                    case SPARK->ParticleTypes.ELECTRIC_SPARK;
                    case FLAME->ParticleTypes.FLAME;
                };
                level.sendParticles(player,particle,false,at.x()+.5,at.y()+.5,at.z()+.5,p.count(),p.spread(),p.spread(),p.spread(),p.speed());
            });
            cue.sound().ifPresent(sound->{
                var event=switch(sound){
                    case BURST->SoundEvents.FIREWORK_ROCKET_BLAST;
                    case FLASH->SoundEvents.AMETHYST_BLOCK_CHIME;
                    case SMOKE->SoundEvents.FIRE_EXTINGUISH;
                    case FIRE->SoundEvents.FLINTANDSTEEL_USE;
                    case IMPACT->SoundEvents.ARROW_HIT;
                    case DECOY->SoundEvents.CROSSBOW_SHOOT;
                };
                player.connection.send(new ClientboundSoundPacket(Holder.direct(event),SoundSource.PLAYERS,at.x()+.5,at.y()+.5,at.z()+.5,0.8f,1.0f,level.getRandom().nextLong()));
            });
        }
    }

}
